package io.github.tgoeury.escarcelle

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.tgoeury.escarcelle.data.Repository
import io.github.tgoeury.escarcelle.data.local.AppDatabase
import io.github.tgoeury.escarcelle.data.prefs.Prefs
import io.github.tgoeury.escarcelle.data.remote.ApiFactory
import io.github.tgoeury.escarcelle.data.remote.ClaimRequest
import io.github.tgoeury.escarcelle.data.remote.EscarcelleApi
import io.github.tgoeury.escarcelle.data.remote.SUPPORTED_API_VERSION
import io.github.tgoeury.escarcelle.data.sync.DaoSyncStore
import io.github.tgoeury.escarcelle.data.sync.SyncEngine
import io.github.tgoeury.escarcelle.data.sync.SyncOutcome
import io.github.tgoeury.escarcelle.data.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.HttpException

/** Dépendances de l'application (injection manuelle, ADR-006). */
class AppContainer(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob())
    val database = AppDatabase.create(context)
    val prefs = Prefs(context)
    val repository = Repository(database.docs(), prefs) {
        SyncScheduler.soon(context)
        // Les alertes se calculent sur les données locales (ADR-020) : pas besoin d'attendre que
        // le worker de synchro, soumis au réseau, passe.
        scope.launch { notifyNow() }
    }
    private val engine = SyncEngine(DaoSyncStore(database.docs()))
    val scanner = io.github.tgoeury.escarcelle.ocr.Scanner(context)
    private val attachmentsDir = java.io.File(context.filesDir, "attachments").apply { mkdirs() }
    private val syncLock = Mutex()
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    private val appHeader = BuildConfigInfo.appHeader(context)
    val updater = io.github.tgoeury.escarcelle.update.Updater(context, this)
    /** Écran à ouvrir demandé de l'extérieur (notification de mise à jour). */
    val pendingRoute = MutableStateFlow<String?>(null)

    @Volatile private var token: String? = null
    @Volatile private var cached: Pair<String, EscarcelleApi>? = null

    fun api(url: String): EscarcelleApi {
        val key = ApiFactory.normalize(url)
        cached?.let { (u, api) -> if (u == key) return api }
        return ApiFactory.create(key, appHeader) { token }.also { cached = key to it }
    }

    sealed interface PairResult {
        data object Ok : PairResult
        data object BadCode : PairResult
        data object Unreachable : PairResult
        data class Incompatible(val version: Int) : PairResult
    }

    /** Échange le code contre un jeton, puis récupère toutes les données du foyer. */
    suspend fun pair(url: String, code: String): PairResult {
        val api = api(url)
        val health = try {
            api.health()
        } catch (e: Exception) {
            Log.w("Escarcelle", "appairage : ${ApiFactory.normalize(url)} injoignable", e)
            return PairResult.Unreachable
        }
        if (health.apiVersion != SUPPORTED_API_VERSION) return PairResult.Incompatible(health.apiVersion)
        val claim = try {
            api.claim(ClaimRequest(code = code.trim(), deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()))
        } catch (e: HttpException) {
            return PairResult.BadCode
        } catch (e: Exception) {
            return PairResult.Unreachable
        }
        repository.clearAll()
        prefs.paired(ApiFactory.normalize(url).trimEnd('/'), claim.token, claim.deviceId, claim.apiVersion)
        token = claim.token
        syncNow()
        SyncScheduler.periodic(context)
        return PairResult.Ok
    }

    /** Synchronise maintenant (un seul échange à la fois, même avec le worker en parallèle). */
    suspend fun syncNow(): SyncOutcome = syncLock.withLock {
        val settings = prefs.current()
        val url = settings.serverUrl ?: return SyncOutcome.Failed("non appairé")
        token = settings.token
        _syncing.value = true
        try {
            val outcome = engine.run(api(url), settings.cursor, settings.personId) { prefs.setCursor(it) }
            val now = System.currentTimeMillis()
            when (outcome) {
                is SyncOutcome.Done -> {
                    prefs.syncResult(now, reachable = true, error = null)
                    uploadAttachments(api(url))
                    uploadStatements(api(url))
                    adoptPublicUrl(url, outcome.publicUrl)
                }
                SyncOutcome.Unreachable -> prefs.syncResult(now, reachable = false, error = null)
                is SyncOutcome.Incompatible -> prefs.syncResult(now, true, "api:${outcome.serverApiVersion}")
                is SyncOutcome.Failed -> prefs.syncResult(now, true, outcome.message)
            }
            outcome
        } finally {
            _syncing.value = false
        }
    }

    /** ADR-027 : le serveur annonce une nouvelle adresse (ex. passage à HTTPS) → l'adopter si joignable. */
    private suspend fun adoptPublicUrl(current: String, announced: String?) {
        if (announced.isNullOrBlank()) return
        val next = ApiFactory.normalize(announced).trimEnd('/')
        if (next == ApiFactory.normalize(current).trimEnd('/')) return
        val ok = try {
            api(next).health().app == "escarcelle"
        } catch (e: Exception) {
            false
        }
        if (ok) prefs.setServerUrl(next)
    }

    private val notifier = io.github.tgoeury.escarcelle.notify.Notifier(context, repository, prefs)

    /** Fichier local d'une pièce jointe (photo compressée ou PDF), s'il est présent. */
    fun attachmentFile(id: String): java.io.File? =
        listOf("jpg", "pdf").map { java.io.File(attachmentsDir, "$id.$it") }.firstOrNull { it.exists() }

    /** Rattache un fichier préparé par le scanner à l'opération (ADR-021). */
    suspend fun attach(operationId: String, file: io.github.tgoeury.escarcelle.ocr.PendingFile) {
        val id = io.github.tgoeury.escarcelle.core.Ids.uuid7()
        val source = java.io.File(file.path)
        val ext = if (file.mime == "application/pdf") "pdf" else "jpg"
        if (!source.renameTo(java.io.File(attachmentsDir, "$id.$ext"))) return
        repository.save(
            io.github.tgoeury.escarcelle.data.model.Entity.ATTACHMENT,
            io.github.tgoeury.escarcelle.data.model.AttachmentData(operationId, file.mime, file.name),
            io.github.tgoeury.escarcelle.data.model.AttachmentData.serializer(),
            id,
        )
    }

    // ── Relevés (A-12) : analysés sur le serveur ; file d'attente hors réseau ─────────────
    private val statementsDir = java.io.File(context.filesDir, "statements").apply { mkdirs() }

    data class PendingStatement(val file: java.io.File, val name: String, val accountId: String?, val error: String? = null)

    fun pendingStatements(): List<PendingStatement> = statementsDir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { meta ->
        val o = runCatching { io.github.tgoeury.escarcelle.data.model.WireJson.parseToJsonElement(meta.readText()) as kotlinx.serialization.json.JsonObject }.getOrNull()
            ?: return@mapNotNull null
        val file = java.io.File(statementsDir, meta.nameWithoutExtension)
        if (!file.exists()) return@mapNotNull null
        fun str(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        PendingStatement(file, str("name") ?: file.name, str("account"), str("error"))
    }.sortedBy { it.file.lastModified() }

    /** Copie le fichier choisi dans la file ; il partira à la prochaine synchro. */
    fun queueStatement(uri: android.net.Uri, name: String, accountId: String?) {
        val id = io.github.tgoeury.escarcelle.core.Ids.uuid7()
        val target = java.io.File(statementsDir, id)
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        val meta = kotlinx.serialization.json.buildJsonObject {
            put("name", kotlinx.serialization.json.JsonPrimitive(name))
            put("account", kotlinx.serialization.json.JsonPrimitive(accountId))
        }
        java.io.File(statementsDir, "$id.json").writeText(meta.toString())
        io.github.tgoeury.escarcelle.data.sync.SyncScheduler.soon(context, delaySeconds = 0)
    }

    fun dropPendingStatement(p: PendingStatement) {
        p.file.delete()
        java.io.File(statementsDir, p.file.name + ".json").delete()
    }

    /** Envoie les relevés en attente ; un renvoi est sans effet côté serveur (idempotent). */
    private suspend fun uploadStatements(api: EscarcelleApi) {
        for (p in pendingStatements()) {
            val part = okhttp3.MultipartBody.Part.createFormData("file", p.name, p.file.asRequestBody("application/octet-stream".toMediaType()))
            if (p.error != null) continue
            try {
                api.uploadStatement(part, p.accountId)
                dropPendingStatement(p)
            } catch (e: HttpException) {
                if (e.code() in 400..499) {
                    // Fichier refusé (illisible, trop gros) : on garde le motif, sans réessayer.
                    val detail = e.response()?.errorBody()?.string()?.take(300) ?: e.message()
                    val meta = kotlinx.serialization.json.buildJsonObject {
                        put("name", kotlinx.serialization.json.JsonPrimitive(p.name))
                        put("account", kotlinx.serialization.json.JsonPrimitive(p.accountId))
                        put("error", kotlinx.serialization.json.JsonPrimitive(detail))
                    }
                    java.io.File(statementsDir, p.file.name + ".json").writeText(meta.toString())
                }
            } catch (e: Exception) {
                return // serveur injoignable : on réessaiera à la prochaine synchro
            }
        }
    }

    /** API du serveur appairé (écrans en ligne : relevés). */
    suspend fun currentApi(): EscarcelleApi? {
        val s = prefs.current()
        token = s.token
        return s.serverUrl?.let(::api)
    }

    /** Envoie les fichiers dont les métadonnées sont déjà sur le serveur mais pas le contenu. */
    private suspend fun uploadAttachments(api: EscarcelleApi) {
        for (doc in database.docs().all(io.github.tgoeury.escarcelle.data.model.Entity.ATTACHMENT)) {
            if (doc.dirty || doc.revision == 0L || doc.meta?.contains("\"has_file\":true") == true) continue
            val file = attachmentFile(doc.id) ?: continue
            val mime = if (file.extension == "pdf") "application/pdf" else "image/jpeg"
            runCatching {
                api.uploadFile(doc.id, file.asRequestBody(mime.toMediaType()))
            }
        }
    }

    /** Fichier à ouvrir pour une pièce jointe : local, sinon téléchargé depuis le serveur. */
    suspend fun fetchAttachment(id: String, mime: String): java.io.File? {
        attachmentFile(id)?.let { return it }
        val url = prefs.current().serverUrl ?: return null
        token = prefs.current().token
        return runCatching {
            val body = api(url).downloadFile(id)
            java.io.File(attachmentsDir, "$id.${if (mime == "application/pdf") "pdf" else "jpg"}").also { f ->
                body.byteStream().use { input -> f.outputStream().use { input.copyTo(it) } }
            }
        }.getOrNull()
    }

    /** Calcule et envoie les notifications dues (alertes, objectifs, résumé hebdomadaire). */
    suspend fun notifyNow() {
        runCatching { notifier.check() }.onFailure { Log.w("Escarcelle", "notifications", it) }
    }

    /** Après chaque synchro du worker : notifications (ADR-020), mise à jour de l'appli (ADR-047). */
    suspend fun afterSync() {
        notifyNow()
        runCatching { updater.backgroundCheck() }
    }

    /** Oublie le serveur et efface toutes les données locales. */
    suspend fun reset() {
        SyncScheduler.cancel(context)
        repository.clearAll()
        prefs.clear()
        token = null
        cached = null
    }
}

package io.github.tgoeury.escarcelle.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.BuildConfigInfo
import io.github.tgoeury.escarcelle.MainActivity
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.remote.AppUpdateInfo
import io.github.tgoeury.escarcelle.ui.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.File

/** Où en est la mise à jour de l'appli ; partagé entre l'écran Réglages et le récepteur d'installation. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object NoneOnServer : UpdateState
    data class Available(val info: AppUpdateInfo) : UpdateState
    data class Downloading(val info: AppUpdateInfo, val progress: Float) : UpdateState
    data class Verifying(val info: AppUpdateInfo) : UpdateState
    data class Installing(val info: AppUpdateInfo) : UpdateState
    data class Failed(val error: UpdateError, val info: AppUpdateInfo? = null, val detail: String? = null) : UpdateState
}

enum class UpdateError { UNREACHABLE, DOWNLOAD, CHECKSUM, PACKAGE, SIGNATURE, INSTALL }

/**
 * Mise à jour de l'appli depuis le serveur appairé (ADR-047) : vérification, téléchargement,
 * contrôles (sha256, paquet, versionCode, certificat de signature), puis installation par
 * PackageInstaller. Une mise à jour en place conserve les préférences et la base locale.
 */
class Updater(private val context: Context, private val container: AppContainer) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private val dir get() = File(context.cacheDir, "update")

    fun installedCode(): Long = BuildConfigInfo.versionCode(context)

    /** Android 8+ : l'utilisateur doit autoriser Escarcelle à installer des applis (une fois). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    private sealed interface Fetch {
        data class Found(val info: AppUpdateInfo) : Fetch
        data object None : Fetch
        data object Unreachable : Fetch
    }

    private suspend fun fetch(): Fetch {
        val api = container.currentApi() ?: return Fetch.Unreachable
        return try {
            Fetch.Found(api.appUpdate())
        } catch (e: HttpException) {
            if (e.code() == 404) Fetch.None else Fetch.Unreachable
        } catch (e: Exception) {
            Fetch.Unreachable
        }
    }

    /** Vérification demandée depuis les Réglages. */
    suspend fun check() {
        _state.value = UpdateState.Checking
        _state.value = when (val result = fetch()) {
            is Fetch.Found -> {
                container.prefs.setUpdateChecked(System.currentTimeMillis())
                if (UpdateRules.isNewer(installedCode(), result.info.versionCode)) UpdateState.Available(result.info) else UpdateState.UpToDate
            }
            Fetch.None -> UpdateState.NoneOnServer
            Fetch.Unreachable -> UpdateState.Failed(UpdateError.UNREACHABLE)
        }
    }

    /** Après une synchro du worker, au plus une fois par jour : notification si une version est disponible. */
    suspend fun backgroundCheck(now: Long = System.currentTimeMillis()) {
        val prefs = container.prefs
        if (!UpdateRules.backgroundCheckDue(prefs.updateLastCheck(), now)) return
        val info = when (val result = fetch()) {
            is Fetch.Found -> result.info
            Fetch.None -> null
            Fetch.Unreachable -> return // on réessaiera à la prochaine synchro
        }
        prefs.setUpdateChecked(now)
        if (info == null) return
        val installed = installedCode()
        if (UpdateRules.isNewer(installed, info.versionCode) && _state.value.let { it is UpdateState.Idle || it is UpdateState.UpToDate }) {
            _state.value = UpdateState.Available(info)
        }
        if (UpdateRules.shouldNotify(installed, info.versionCode, prefs.updateNotifiedCode()) && notifyAvailable(info)) {
            prefs.setUpdateNotified(info.versionCode)
        }
    }

    /** Télécharge, vérifie puis lance l'installation. L'autorisation d'installer doit être accordée. */
    suspend fun downloadAndInstall(info: AppUpdateInfo) {
        val file = try {
            download(info)
        } catch (e: Exception) {
            Log.w(TAG, "téléchargement de la mise à jour", e)
            _state.value = UpdateState.Failed(UpdateError.DOWNLOAD, info, e.message)
            return
        }
        _state.value = UpdateState.Verifying(info)
        val error = withContext(Dispatchers.IO) { verify(file, info) }
        if (error != null) {
            file.delete()
            _state.value = UpdateState.Failed(error, info)
            return
        }
        _state.value = UpdateState.Installing(info)
        try {
            withContext(Dispatchers.IO) { install(file) }
        } catch (e: Exception) {
            Log.w(TAG, "installation de la mise à jour", e)
            _state.value = UpdateState.Failed(UpdateError.INSTALL, info, e.message)
        }
    }

    private suspend fun download(info: AppUpdateInfo): File = withContext(Dispatchers.IO) {
        val api = container.currentApi() ?: error("non appairé")
        dir.deleteRecursively()
        dir.mkdirs()
        val target = File(dir, "escarcelle-${info.versionCode}.apk")
        _state.value = UpdateState.Downloading(info, 0f)
        api.downloadApk().use { body ->
            val total = body.contentLength().takeIf { it > 0 } ?: info.size
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val percent = (done * 100 / total.coerceAtLeast(1)).toInt()
                        if (percent != shown) {
                            shown = percent
                            _state.value = UpdateState.Downloading(info, (done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }
        target
    }

    /** Contrôles avant installation : des messages clairs plutôt qu'un échec obscur de l'installeur. */
    private fun verify(file: File, info: AppUpdateInfo): UpdateError? {
        if (file.length() != info.size || !UpdateRules.sameDigest(info.sha256, UpdateRules.sha256(file))) return UpdateError.CHECKSUM
        val pm = context.packageManager
        val archive = archiveInfo(pm, file) ?: return UpdateError.PACKAGE
        if (archive.packageName != context.packageName) return UpdateError.PACKAGE
        if (!UpdateRules.isNewer(installedCode(), archive.longVersionCode)) return UpdateError.PACKAGE
        val installed = installedInfo(pm)
        val theirs = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val ours = installed?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        // Certificat illisible d'un côté : on laisse l'installeur trancher (il refusera s'il diffère).
        if (theirs != null && ours != null && theirs != ours) return UpdateError.SIGNATURE
        return null
    }

    private fun archiveInfo(pm: PackageManager, file: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
        }

    private fun installedInfo(pm: PackageManager): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }.getOrNull()

    private fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            // Android 12+ : sans écran de confirmation quand Escarcelle s'est déjà installée elle-même.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            file.inputStream().use { input ->
                session.openWrite("escarcelle.apk", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context, sessionId, intent,
                // Mutable : l'installeur y ajoute le statut et l'écran de confirmation.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    // ── Retours de l'installeur (InstallReceiver) ──────────────────────────────────────────
    internal fun onInstallAborted() {
        val info = (state.value as? UpdateState.Installing)?.info
        _state.value = if (info != null) UpdateState.Available(info) else UpdateState.Idle
    }

    internal fun onInstallFailed(message: String?) {
        val info = (state.value as? UpdateState.Installing)?.info
        _state.value = UpdateState.Failed(UpdateError.INSTALL, info, message)
    }

    /** Après la mise à jour (MY_PACKAGE_REPLACED) : on efface l'APK téléchargé. */
    fun cleanUp() {
        dir.deleteRecursively()
    }

    // ── Notifications ─────────────────────────────────────────────────────────────────────
    private fun notificationsAllowed(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun channel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_updates), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(id: Int, title: String, text: String): Boolean {
        if (!notificationsAllowed()) return false
        channel()
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROUTE, Routes.SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val intent = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ph_download_simple)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
        return true
    }

    private fun notifyAvailable(info: AppUpdateInfo): Boolean = post(
        NOTIFICATION_AVAILABLE,
        context.getString(R.string.update_notif_title, info.versionName),
        context.getString(R.string.update_notif_text),
    )

    fun notifyInstalled() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_AVAILABLE)
        post(NOTIFICATION_INSTALLED, context.getString(R.string.update_installed_title, BuildConfigInfo.versionName(context)),
            context.getString(R.string.update_installed_text))
    }

    companion object {
        private const val TAG = "Escarcelle"
        private const val CHANNEL = "updates"
        private const val NOTIFICATION_AVAILABLE = 4701
        private const val NOTIFICATION_INSTALLED = 4702
    }
}

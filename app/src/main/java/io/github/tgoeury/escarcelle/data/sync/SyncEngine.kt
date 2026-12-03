package io.github.tgoeury.escarcelle.data.sync

import io.github.tgoeury.escarcelle.core.Clock
import io.github.tgoeury.escarcelle.data.local.Doc
import io.github.tgoeury.escarcelle.data.local.DocDao
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.remote.Change
import io.github.tgoeury.escarcelle.data.remote.EscarcelleApi
import io.github.tgoeury.escarcelle.data.remote.RemoteItem
import io.github.tgoeury.escarcelle.data.remote.SUPPORTED_API_VERSION
import io.github.tgoeury.escarcelle.data.remote.SyncRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Accès au stockage local nécessaire à la synchro (Room en production, mémoire en test). */
interface SyncStore {
    suspend fun get(entity: String, id: String): Doc?
    suspend fun put(doc: Doc)
    suspend fun dirty(): List<Doc>
    suspend fun markClean(entity: String, id: String, updatedAt: Long)
    suspend fun markError(entity: String, id: String, updatedAt: Long, error: String)
}

class DaoSyncStore(private val dao: DocDao) : SyncStore {
    override suspend fun get(entity: String, id: String) = dao.get(entity, id)
    override suspend fun put(doc: Doc) = dao.put(doc)
    override suspend fun dirty() = dao.dirty()
    override suspend fun markClean(entity: String, id: String, updatedAt: Long) = dao.markClean(entity, id, updatedAt)
    override suspend fun markError(entity: String, id: String, updatedAt: Long, error: String) =
        dao.markError(entity, id, updatedAt, error)
}

sealed interface SyncOutcome {
    data class Done(
        val pushed: Int,
        val pulled: Int,
        val rejected: Int,
        val revision: Long,
        val publicUrl: String?,
    ) : SyncOutcome
    /** Serveur injoignable : on attend d'être sur son réseau (pas d'erreur, pas de nouvel essai). */
    data object Unreachable : SyncOutcome
    data class Incompatible(val serverApiVersion: Int) : SyncOutcome
    data class Failed(val message: String) : SyncOutcome
}

/**
 * Synchronisation côté téléphone (ADR-008, architecture.md § 4).
 *
 * - envoie les objets modifiés localement (`dirty`), puis tire ceux des autres appareils ;
 * - « la dernière modification gagne » : un objet reçu n'écrase pas une modification locale
 *   plus récente encore en attente ;
 * - un objet n'est marqué envoyé que s'il n'a pas changé pendant l'échange (comparaison de
 *   `updatedAt`) : une saisie faite pendant la synchro part au passage suivant.
 */
class SyncEngine(private val store: SyncStore) {
    suspend fun run(
        api: EscarcelleApi,
        cursor: Long,
        personId: String?,
        saveCursor: suspend (Long) -> Unit,
    ): SyncOutcome {
        val health = try {
            api.health()
        } catch (e: Exception) {
            return SyncOutcome.Unreachable
        }
        if (health.apiVersion != SUPPORTED_API_VERSION) return SyncOutcome.Incompatible(health.apiVersion)

        return try {
            // Serveur restauré depuis une sauvegarde : son compteur a reculé sous notre curseur.
            // On repart de zéro pour récupérer l'état restauré (nos modifications en attente partent quand même).
            var since = if (health.revision < cursor) 0 else cursor
            val outgoing = store.dirty().sortedBy { Entity.ORDER.indexOf(it.entity) }
            var changes = outgoing.map(::toChange)
            val sent = outgoing.associateBy { it.entity to it.id }
            var pushed = 0
            var rejected = 0
            var pulled = 0
            do {
                val response = api.sync(SyncRequest(personId = personId, sinceRevision = since, changes = changes))
                for (result in response.results) {
                    val doc = sent[result.entity to result.id] ?: continue
                    when (result.status) {
                        "applied" -> {
                            store.markClean(doc.entity, doc.id, doc.updatedAt)
                            pushed++
                        }
                        "stale" -> {
                            // L'état du serveur l'emporte, sauf si l'objet a encore changé ici
                            // pendant l'échange : cette nouvelle version partira au prochain passage.
                            val local = store.get(doc.entity, doc.id)
                            val current = result.current
                            if (current != null && (local == null || local.updatedAt == doc.updatedAt)) {
                                store.put(fromRemote(result.entity, current))
                            }
                        }
                        else -> {
                            store.markError(doc.entity, doc.id, doc.updatedAt, result.error ?: result.status)
                            rejected++
                        }
                    }
                }
                for (item in response.changes) {
                    val entity = item.entity ?: continue
                    val incoming = fromRemote(entity, item)
                    val local = store.get(entity, item.id)
                    if (local != null && local.dirty && local.updatedAt > incoming.updatedAt) continue
                    store.put(incoming)
                    pulled++
                }
                since = response.revision
                saveCursor(since)
                changes = emptyList()
            } while (response.hasMore)
            SyncOutcome.Done(pushed, pulled, rejected, since, health.publicUrl)
        } catch (e: Exception) {
            SyncOutcome.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        fun toChange(doc: Doc): Change = Change(
            entity = doc.entity,
            id = doc.id,
            op = if (doc.deleted) "delete" else "upsert",
            updatedAt = Clock.iso(doc.updatedAt),
            data = if (doc.deleted) null else io.github.tgoeury.escarcelle.data.model.WireJson
                .parseToJsonElement(doc.data) as JsonObject,
        )

        fun fromRemote(entity: String, item: RemoteItem): Doc {
            fun meta(key: String) = (item.meta[key] as? JsonPrimitive)?.contentOrNull
            return Doc(
                entity = entity,
                id = item.id,
                data = item.data.toString(),
                meta = item.meta.toString(),
                updatedAt = meta("updated_at")?.let(Clock::parseIso) ?: 0,
                updatedBy = meta("updated_by"),
                deviceId = meta("device_id"),
                deleted = meta("deleted_at") != null,
                revision = item.meta["revision"]?.jsonPrimitive?.longOrNull ?: 0,
                dirty = false,
                syncError = null,
                day = (item.data["date"] as? JsonPrimitive)?.contentOrNull,
            )
        }
    }
}

package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.data.local.Doc
import io.github.tgoeury.escarcelle.data.sync.SyncStore

/** Stockage local en mémoire, mêmes règles que les requêtes du DocDao. */
class FakeStore : SyncStore {
    val docs = linkedMapOf<Pair<String, String>, Doc>()

    override suspend fun get(entity: String, id: String) = docs[entity to id]
    override suspend fun put(doc: Doc) {
        docs[doc.entity to doc.id] = doc
    }
    override suspend fun dirty() = docs.values.filter { it.dirty }
    override suspend fun markClean(entity: String, id: String, updatedAt: Long) {
        docs[entity to id]?.takeIf { it.updatedAt == updatedAt }?.let {
            docs[entity to id] = it.copy(dirty = false, syncError = null)
        }
    }
    override suspend fun markError(entity: String, id: String, updatedAt: Long, error: String) {
        docs[entity to id]?.takeIf { it.updatedAt == updatedAt }?.let {
            docs[entity to id] = it.copy(dirty = false, syncError = error)
        }
    }

    /** Équivalent de Repository.save pour les tests. */
    fun edit(entity: String, id: String, json: String, at: Long, deleted: Boolean = false) {
        val previous = docs[entity to id]
        docs[entity to id] = Doc(
            entity = entity, id = id, data = json, meta = previous?.meta,
            updatedAt = maxOf(at, (previous?.updatedAt ?: 0) + 1), deleted = deleted, dirty = true,
            day = Regex("\"date\":\"([0-9-]+)\"").find(json)?.groupValues?.get(1),
        )
    }

    fun live(entity: String) = docs.values.filter { it.entity == entity && !it.deleted }
}

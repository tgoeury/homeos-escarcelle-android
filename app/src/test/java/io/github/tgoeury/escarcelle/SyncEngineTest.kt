package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.core.Clock
import io.github.tgoeury.escarcelle.data.remote.ChangeResult
import io.github.tgoeury.escarcelle.data.remote.ClaimRequest
import io.github.tgoeury.escarcelle.data.remote.ClaimResponse
import io.github.tgoeury.escarcelle.data.remote.EscarcelleApi
import io.github.tgoeury.escarcelle.data.remote.Health
import io.github.tgoeury.escarcelle.data.remote.RemoteItem
import io.github.tgoeury.escarcelle.data.remote.SyncRequest
import io.github.tgoeury.escarcelle.data.remote.SyncResponse
import io.github.tgoeury.escarcelle.data.sync.SyncEngine
import io.github.tgoeury.escarcelle.data.sync.SyncOutcome
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Règles de fusion côté téléphone, avec un serveur simulé dont on écrit les réponses. */
class SyncEngineTest {
    private class ScriptedApi(var reachable: Boolean = true, val replies: ArrayDeque<(SyncRequest) -> SyncResponse>, val revision: Long = 0) : EscarcelleApi {
        val requests = mutableListOf<SyncRequest>()
        override suspend fun health(): Health {
            if (!reachable) throw IOException("injoignable")
            return Health("ok", "escarcelle", "0.1.0", 1, revision, null)
        }
        override suspend fun sync(body: SyncRequest): SyncResponse {
            requests += body
            return replies.removeFirst()(body)
        }
        override suspend fun claim(body: ClaimRequest): ClaimResponse = error("inutile")
        override suspend fun uploadFile(id: String, body: RequestBody): JsonObject = error("inutile")
        override suspend fun downloadFile(id: String): ResponseBody = error("inutile")
        override suspend fun uploadStatement(file: MultipartBody.Part, accountId: String?) = error("inutile")
        override suspend fun listImports() = error("inutile")
        override suspend fun getImport(id: String) = error("inutile")
        override suspend fun resolve(id: String, line: String, body: io.github.tgoeury.escarcelle.data.remote.Resolution) = error("inutile")
        override suspend fun rescan(id: String) = error("inutile")
        override suspend fun resolveMany(id: String, body: io.github.tgoeury.escarcelle.data.remote.BatchResolution) = error("inutile")
        override suspend fun appUpdate() = error("inutile")
        override suspend fun downloadApk() = error("inutile")
    }

    private fun remote(id: String, name: String, at: Long, deleted: Boolean = false, entity: String? = "person") = RemoteItem(
        entity = entity,
        id = id,
        data = buildJsonObject { put("name", name) },
        meta = buildJsonObject {
            put("revision", 5)
            put("updated_at", Clock.iso(at))
            put("deleted_at", if (deleted) JsonPrimitive(Clock.iso(at)) else JsonPrimitive(null as String?))
        },
    )

    private fun response(results: List<ChangeResult> = emptyList(), changes: List<RemoteItem> = emptyList(), revision: Long = 10, more: Boolean = false) =
        SyncResponse(revision, more, Clock.iso(0), results, changes)

    @Test
    fun unreachableServerIsNotAnError() = runTest {
        val store = FakeStore().apply { edit("person", "p1", """{"name":"A"}""", 1000) }
        val outcome = SyncEngine(store).run(ScriptedApi(reachable = false, replies = ArrayDeque()), 0, null) {}
        assertEquals(SyncOutcome.Unreachable, outcome)
        assertTrue(store.docs.getValue("person" to "p1").dirty) // toujours en attente
    }

    @Test
    fun appliedChangesAreCleanedAndCursorSaved() = runTest {
        val store = FakeStore().apply { edit("person", "p1", """{"name":"A"}""", 1000) }
        var saved = -1L
        val api = ScriptedApi(replies = ArrayDeque(listOf({ req ->
            assertEquals("upsert", req.changes.single().op)
            assertEquals("1970-01-01T00:00:01.000Z", req.changes.single().updatedAt)
            response(listOf(ChangeResult("person", "p1", "applied")), revision = 42)
        })))
        val outcome = SyncEngine(store).run(api, 0, "me") { saved = it }
        assertTrue(outcome is SyncOutcome.Done)
        assertFalse(store.docs.getValue("person" to "p1").dirty)
        assertEquals(42L, saved)
        assertEquals("me", api.requests.single().personId)
    }

    @Test
    fun editDuringSyncStaysPending() = runTest {
        val store = FakeStore().apply { edit("person", "p1", """{"name":"A"}""", 1000) }
        val api = ScriptedApi(replies = ArrayDeque(listOf({ _ ->
            store.edit("person", "p1", """{"name":"B"}""", 2000) // saisie pendant l'échange
            response(listOf(ChangeResult("person", "p1", "applied")))
        })))
        SyncEngine(store).run(api, 0, null) {}
        assertTrue(store.docs.getValue("person" to "p1").dirty)
    }

    @Test
    fun incomingDoesNotOverwriteNewerLocalEdit() = runTest {
        val store = FakeStore().apply {
            edit("person", "p1", """{"name":"local récent"}""", 5000)
            edit("person", "p2", """{"name":"local ancien"}""", 1000)
        }
        val api = ScriptedApi(replies = ArrayDeque(listOf({ _ ->
            // Le serveur n'a pas encore traité nos envois (réponse partielle simulée) mais renvoie
            // des versions d'autres appareils : plus ancienne pour p1, plus récente pour p2.
            response(changes = listOf(remote("p1", "distant", 3000), remote("p2", "distant", 4000)))
        })))
        SyncEngine(store).run(api, 0, null) {}
        assertTrue(store.docs.getValue("person" to "p1").data.contains("local récent"))
        assertTrue(store.docs.getValue("person" to "p2").data.contains("distant"))
    }

    @Test
    fun staleTakesServerVersionAndInvalidIsFlagged() = runTest {
        val store = FakeStore().apply {
            edit("person", "p1", """{"name":"perdant"}""", 1000)
            edit("person", "p2", """{"name":""}""", 1000)
        }
        val api = ScriptedApi(replies = ArrayDeque(listOf({ _ ->
            response(
                listOf(
                    ChangeResult("person", "p1", "stale", current = remote("p1", "gagnant", 9000, entity = null)),
                    ChangeResult("person", "p2", "invalid", error = "name: trop court"),
                ),
            )
        })))
        val outcome = SyncEngine(store).run(api, 0, null) {} as SyncOutcome.Done
        assertEquals(1, outcome.rejected)
        assertTrue(store.docs.getValue("person" to "p1").data.contains("gagnant"))
        val p2 = store.docs.getValue("person" to "p2")
        assertFalse(p2.dirty)
        assertEquals("name: trop court", p2.syncError)
    }

    @Test
    fun restoredServerTriggersFullResync() = runTest {
        val store = FakeStore()
        val api = ScriptedApi(revision = 12, replies = ArrayDeque(listOf({ req ->
            assertEquals(0L, req.sinceRevision) // curseur local (500) > révision du serveur (12)
            response(changes = listOf(remote("p1", "restauré", 100)), revision = 12)
        })))
        SyncEngine(store).run(api, 500, null) {}
        assertTrue(store.docs.getValue("person" to "p1").data.contains("restauré"))
    }

    @Test
    fun deletionsTravelBothWaysAndPagesAreFollowed() = runTest {
        val store = FakeStore().apply {
            edit("person", "p1", """{"name":"A"}""", 1000)
            docs["person" to "p1"] = docs.getValue("person" to "p1").copy(dirty = false)
            edit("person", "p1", """{"name":"A"}""", 2000, deleted = true)
        }
        val api = ScriptedApi(replies = ArrayDeque(listOf(
            { req ->
                assertEquals("delete", req.changes.single().op)
                assertEquals(null, req.changes.single().data)
                response(listOf(ChangeResult("person", "p1", "applied")), listOf(remote("p9", "X", 100)), revision = 20, more = true)
            },
            { req ->
                assertEquals(20L, req.sinceRevision)
                assertTrue(req.changes.isEmpty())
                response(changes = listOf(remote("p9", "X", 200, deleted = true)), revision = 30)
            },
        )))
        val outcome = SyncEngine(store).run(api, 0, null) {} as SyncOutcome.Done
        assertEquals(30L, outcome.revision)
        assertTrue(store.live("person").isEmpty())
    }
}

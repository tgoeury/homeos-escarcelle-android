package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.core.Ids
import io.github.tgoeury.escarcelle.data.model.AllocationData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.data.model.WireJson
import io.github.tgoeury.escarcelle.data.remote.ApiFactory
import io.github.tgoeury.escarcelle.data.remote.ClaimRequest
import io.github.tgoeury.escarcelle.data.remote.EscarcelleApi
import io.github.tgoeury.escarcelle.data.sync.SyncEngine
import io.github.tgoeury.escarcelle.data.sync.SyncOutcome
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Critère de sortie de la phase 2, contre un vrai serveur Escarcelle :
 *   ESCARCELLE_TEST_SERVER=http://127.0.0.1:18100 ./gradlew testDebugUnitTest
 * Ignoré sans cette variable (CI de l'app). Le serveur doit être neuf ou dédié au test.
 */
class ServerConvergenceTest {
    private val url = System.getenv("ESCARCELLE_TEST_SERVER")

    private class Phone(val name: String, url: String) {
        var token: String? = null
        val api: EscarcelleApi = ApiFactory.create(url) { token }
        val store = FakeStore()
        var cursor = 0L
        val engine = SyncEngine(store)
        suspend fun sync(person: String? = null): SyncOutcome.Done =
            engine.run(api, cursor, person) { cursor = it } as SyncOutcome.Done
    }

    private fun pairingCode(base: String): String {
        val html = OkHttpClient().newCall(
            Request.Builder().url("$base/appairage").post(FormBody.Builder().build()).build(),
        ).execute().use { it.body.string() }
        return Regex("""class="code">(\d{6})<""").find(html)!!.groupValues[1]
    }

    @Test
    fun twoPhonesWorkOfflineThenConverge() = runTest {
        assumeTrue("ESCARCELLE_TEST_SERVER non défini", url != null)
        val base = url!!.trimEnd('/')
        val a = Phone("A", base)
        val b = Phone("B", base)
        for (phone in listOf(a, b)) {
            phone.token = phone.api.claim(ClaimRequest(pairingCode(base), "test ${phone.name}")).token
            phone.sync()
        }
        val groceries = a.store.live("budget_line").first {
            WireJson.decodeFromString(BudgetLineData.serializer(), it.data).seedKey == "groceries"
        }.id

        // Hors ligne : chacun crée sa personne et saisit des dépenses.
        val alex = Ids.uuid7()
        val sam = Ids.uuid7()
        val t0 = System.currentTimeMillis()
        a.store.edit("person", alex, WireJson.encodeToString(PersonData.serializer(), PersonData("Alex")), t0)
        b.store.edit("person", sam, WireJson.encodeToString(PersonData.serializer(), PersonData("Sam")), t0)
        fun expense(amount: Long, note: String, payer: String) = WireJson.encodeToString(
            OperationData.serializer(),
            OperationData(
                date = "2026-11-24", direction = "out", kind = "expense", amount = amount, note = note,
                paidBy = payer, allocations = listOf(AllocationData(groceries, amount)),
            ),
        )
        val shared = Ids.uuid7()
        a.store.edit("operation", shared, expense(4000, "marché", alex), t0 + 1)
        repeat(3) { a.store.edit("operation", Ids.uuid7(), expense(1000L + it, "A$it", alex), t0 + 2) }
        repeat(2) { b.store.edit("operation", Ids.uuid7(), expense(2000L + it, "B$it", sam), t0 + 2) }

        // Retour sur le réseau : A, puis B (qui reçoit tout), puis A (qui reçoit ce de B).
        assertEquals(5, a.sync(alex).pushed)
        assertEquals(3, b.sync(sam).pushed)
        b.store.edit("operation", shared, expense(4500, "marché corrigé par B", alex), t0 + 10_000)
        a.store.edit("operation", shared, expense(4100, "marché corrigé par A plus tôt", alex), t0 + 5_000)
        b.sync(sam)
        a.sync(alex) // la correction de A est plus ancienne : écartée, celle de B reçue
        b.sync(sam)

        fun state(p: Phone) = p.store.docs.values.filter { !it.deleted && it.entity in setOf("person", "operation") }
            .associate { (it.entity to it.id) to it.data }
        assertEquals(state(a), state(b))
        assertEquals(2, a.store.live("person").size)
        assertEquals(6, a.store.live("operation").size)
        assertTrue(a.store.docs.getValue("operation" to shared).data.contains("corrigé par B"))
        assertTrue(a.store.dirty().isEmpty() && b.store.dirty().isEmpty())
    }
}

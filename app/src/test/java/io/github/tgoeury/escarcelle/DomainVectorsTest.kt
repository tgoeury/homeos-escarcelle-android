package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.core.Accounts
import io.github.tgoeury.escarcelle.core.Allocation
import io.github.tgoeury.escarcelle.core.Balance
import io.github.tgoeury.escarcelle.core.Budget
import io.github.tgoeury.escarcelle.core.Direction
import io.github.tgoeury.escarcelle.core.Goals
import io.github.tgoeury.escarcelle.core.Kind
import io.github.tgoeury.escarcelle.core.Limit
import io.github.tgoeury.escarcelle.core.Line
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.core.Movement
import io.github.tgoeury.escarcelle.core.Operation
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Planned
import io.github.tgoeury.escarcelle.core.Recurrences
import io.github.tgoeury.escarcelle.core.Settlement
import io.github.tgoeury.escarcelle.core.Sharing
import io.github.tgoeury.escarcelle.core.TransferRole
import io.github.tgoeury.escarcelle.core.Window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

/**
 * Exécute les vecteurs de test du serveur (copie dans src/test/resources/test_vectors) :
 * l'app doit calculer exactement comme le serveur (ADR-012).
 */
class DomainVectorsTest {
    companion object {
        /** Versions copiées depuis le serveur ; à mettre à jour avec tools/sync_test_vectors.sh. */
        val EXPECTED_VERSIONS = mapOf(
            "money.json" to 1, "periods.json" to 2, "sharing.json" to 1,
            "budget.json" to 1, "balance.json" to 2, "goals.json" to 1, "normalize.json" to 1,
            "recurring.json" to 1, "account_balance.json" to 1,
        )

        fun load(name: String): JsonObject {
            val text = requireNotNull(DomainVectorsTest::class.java.getResource("/test_vectors/$name")) {
                "vecteur $name absent : lancer tools/sync_test_vectors.sh"
            }.readText()
            return Json.parseToJsonElement(text).jsonObject
        }

        private fun JsonElement?.str(): String? = if (this == null || this is JsonNull) null else jsonPrimitive.content
        private fun JsonObject.s(key: String): String = getValue(key).jsonPrimitive.content
        private fun JsonObject.d(key: String): LocalDate = LocalDate.parse(s(key))
        private fun JsonObject.dOrNull(key: String): LocalDate? = this[key].str()?.let(LocalDate::parse)
        private fun JsonObject.longOrNull(key: String): Long? = this[key].str()?.toLong()
        private fun JsonElement.weights(): Map<String, Int>? =
            if (this is JsonNull) null else jsonObject.mapValues { it.value.jsonPrimitive.int }
        private fun JsonElement.cents(): Map<String, Long> = jsonObject.mapValues { it.value.jsonPrimitive.long }
    }

    @Test
    fun versions() {
        for ((name, version) in EXPECTED_VERSIONS) {
            assertEquals("version de $name", version, load(name).getValue("version").jsonPrimitive.int)
        }
    }

    @Test
    fun money() {
        val v = load("money.json")
        for (c in v.getValue("parse").jsonArray.map { it.jsonObject }) {
            assertEquals(c.s("input"), c.getValue("cents").jsonPrimitive.long, Money.parse(c.s("input")))
        }
        for (text in v.getValue("parse_errors").jsonArray) {
            assertThrows(Money.AmountException::class.java) { Money.parse(text.jsonPrimitive.content) }
        }
        for (c in v.getValue("format").jsonArray.map { it.jsonObject }) {
            assertEquals(c.s("text"), Money.format(c.getValue("cents").jsonPrimitive.long, c.s("locale"), c.s("currency")))
        }
    }

    @Test
    fun periods() {
        val v = load("periods.json")
        for (c in v.getValue("window_for").jsonArray.map { it.jsonObject }) {
            val w = Periods.windowFor(PeriodType.of(c.s("period"))!!, c.d("date"))
            assertEquals(c.toString(), Window(c.d("start"), c.d("end")), w)
        }
        for (c in v.getValue("shift").jsonArray.map { it.jsonObject }) {
            val w = Periods.shift(Window(c.d("start"), c.d("end")), PeriodType.of(c.s("period"))!!, c.getValue("steps").jsonPrimitive.long)
            assertEquals(c.toString(), Window(c.d("expected_start"), c.d("expected_end")), w)
        }
        for (c in v.getValue("elapsed_days").jsonArray.map { it.jsonObject }) {
            assertEquals(c.toString(), c.longOrNull("days"), Periods.elapsedDays(Window(c.d("start"), c.d("end")), c.d("today")))
        }
        for (c in v.getValue("div_round").jsonArray.map { it.jsonObject }) {
            assertEquals(c.toString(), c.getValue("result").jsonPrimitive.long,
                Periods.divRound(c.getValue("numerator").jsonPrimitive.long, c.getValue("denominator").jsonPrimitive.long))
        }
        for (c in v.getValue("scale").jsonArray.map { it.jsonObject }) {
            assertEquals(c.toString(), c.getValue("result").jsonPrimitive.long,
                Periods.scaleAmount(c.getValue("amount").jsonPrimitive.long, PeriodType.of(c.s("from"))!!, PeriodType.of(c.s("to"))!!))
        }
        for (c in v.getValue("spread_targets").jsonArray.map { it.jsonObject }) {
            assertEquals(c.toString(), c.getValue("to").jsonArray.map { it.jsonPrimitive.content },
                Periods.spreadTargets(PeriodType.of(c.s("from"))!!).map { it.wire })
        }
    }

    @Test
    fun sharing() {
        val v = load("sharing.json")
        for (c in v.getValue("split_cents").jsonArray.map { it.jsonObject }) {
            val result = Sharing.splitCents(c.getValue("amount").jsonPrimitive.long, c.getValue("weights").weights()!!)
            assertEquals(c.toString(), c.getValue("expected").cents(), result)
        }
        for (c in v.getValue("resolve_weights").jsonArray.map { it.jsonObject }) {
            val persons = c.getValue("persons").jsonArray.map { it.jsonPrimitive.content }
            val result = Sharing.resolveWeights(c.getValue("shares").weights(), c.getValue("default_split").weights(), persons)
            assertEquals(c.toString(), c.getValue("expected").weights(), result)
        }
    }

    private fun operations(v: JsonObject): List<Operation> {
        val persons = v.getValue("persons").jsonArray.map { it.jsonPrimitive.content }
        val defaultSplit = v.getValue("default_split").weights()
        return v.getValue("operations").jsonArray.map { it.jsonObject }.map { o ->
            Operation(
                id = o.s("id"),
                day = o.d("date"),
                direction = Direction.of(o.s("direction")),
                kind = Kind.of(o.s("kind")),
                amount = o.getValue("amount").jsonPrimitive.long,
                shared = o.getValue("shared").jsonPrimitive.boolean,
                paidBy = o["paid_by"].str(),
                allocations = (o["allocations"] as? JsonArray).orEmpty().map {
                    Allocation(it.jsonObject.s("line_id"), it.jsonObject.getValue("amount").jsonPrimitive.long)
                },
                weights = Sharing.resolveWeights(o["shares"]?.weights(), defaultSplit, persons),
                transferRole = TransferRole.of(o["transfer_role"].str()),
                topupLineId = o["topup_line_id"].str(),
                topupPeriod = PeriodType.of(o["topup_period"].str()),
                goalId = o["goal_id"].str(),
                joint = o["joint"]?.jsonPrimitive?.boolean ?: false,
            )
        }
    }

    @Test
    fun budget() {
        val v = load("budget.json")
        val ops = operations(v)
        val lines = v.getValue("lines").jsonArray.map { Line(it.jsonObject.s("id"), it.jsonObject["parent_id"].str()) }
        for (c in v.getValue("consumption").jsonArray.map { it.jsonObject }) {
            val result = Budget.consumption(ops, lines, Window(c.d("start"), c.d("end")), c["line_id"].str(), c["person_id"].str())
            assertEquals(c.toString(), c.getValue("expected").jsonPrimitive.long, result)
        }
        val limits = v.getValue("limits").jsonArray.map { it.jsonObject }.associate { x ->
            x.s("id") to Limit(
                id = x.s("id"), period = PeriodType.of(x.s("period"))!!, amount = x.getValue("amount").jsonPrimitive.long,
                lineId = x["line_id"].str(), personId = x["person_id"].str(),
                startsOn = x.dOrNull("starts_on"), endsOn = x.dOrNull("ends_on"),
            )
        }
        val today = v.d("today")
        val threshold = v.getValue("alert_threshold_pct").jsonPrimitive.int
        for (c in v.getValue("limit_status").jsonArray.map { it.jsonObject }) {
            val s = Budget.limitStatus(limits.getValue(c.s("limit_id")), ops, lines, c.d("date"), today, threshold)
            val label = c.toString()
            assertEquals(label, Window(c.d("start"), c.d("end")), s.window)
            assertEquals(label, c.getValue("consumed").jsonPrimitive.long, s.consumed)
            assertEquals(label, c.getValue("base_amount").jsonPrimitive.long, s.baseAmount)
            assertEquals(label, c.getValue("topup").jsonPrimitive.long, s.topup)
            assertEquals(label, c.s("state"), s.state.wire)
            assertEquals(label, c.longOrNull("projected"), s.projected)
        }
    }

    @Test
    fun balance() {
        val budget = load("budget.json")
        val v = load("balance.json")
        val ops = operations(budget)
        val persons = budget.getValue("persons").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(v.getValue("expected_without_settlements").cents(), Balance.balances(ops, emptyList(), persons))
        val settlements = v.getValue("settlements").jsonArray.map { it.jsonObject }.map {
            Settlement(it.s("from_person"), it.s("to_person"), it.getValue("amount").jsonPrimitive.long)
        }
        val result = Balance.balances(ops, settlements, persons)
        assertEquals(v.getValue("expected").cents(), result)
        fun suggestions(e: JsonElement) = e.jsonArray.map { it.jsonObject }.map {
            Settlement(it.s("from_person"), it.s("to_person"), it.getValue("amount").jsonPrimitive.long)
        }
        assertEquals(suggestions(v.getValue("expected_suggestions")), Balance.suggestSettlements(result))
        for (c in v.getValue("suggestions").jsonArray.map { it.jsonObject }) {
            assertEquals(suggestions(c.getValue("expected")), Balance.suggestSettlements(c.getValue("balance").cents()))
        }
        // Mode compte joint (ADR-045) : l'opération du compte joint sort de l'équilibre.
        val joint = v.getValue("joint").jsonObject
        val jointOps = operations(JsonObject(budget + ("operations" to joint.getValue("operations"))))
        assertEquals(joint.getValue("expected").cents(), Balance.balances(jointOps, emptyList(), persons))
    }

    @Test
    fun recurring() {
        val v = load("recurring.json")
        for (c in v.getValue("pending").jsonArray.map { it.jsonObject }) {
            val result = Recurrences.pending(
                c.d("anchor"), Recurrences.Frequency.of(c.s("frequency")), c.dOrNull("until"),
                c.getValue("paid").jsonArray.map { LocalDate.parse(it.jsonPrimitive.content) },
                Window(c.d("start"), c.d("end")), c.d("today"),
            )
            assertEquals(c.s("_comment"), c.getValue("expected").jsonArray.map { it.jsonPrimitive.content }, result.map { it.toString() })
        }
        val pl = v.getValue("planned").jsonObject
        val persons = pl.getValue("persons").jsonArray.map { it.jsonPrimitive.content }
        val weights = Sharing.resolveWeights(null, pl.getValue("default_split").weights(), persons)
        val lines = pl.getValue("lines").jsonArray.map { Line(it.jsonObject.s("id"), it.jsonObject["parent_id"].str()) }
        val dues = pl.getValue("dues").jsonArray.map { it.jsonObject }.map { x ->
            val shared = x.getValue("shared").jsonPrimitive.boolean
            Planned(x.d("date"), x.s("line_id"), x.getValue("amount").jsonPrimitive.long, shared, if (shared) weights else emptyMap())
        }
        for (c in pl.getValue("cases").jsonArray.map { it.jsonObject }) {
            val result = Budget.planned(dues, lines, Window(c.d("start"), c.d("end")), c["line_id"].str(), c["person_id"].str())
            assertEquals(c.s("_comment"), c.getValue("expected").jsonPrimitive.long, result)
        }
        for (c in pl.getValue("limit_status").jsonArray.map { it.jsonObject }) {
            val x = c.getValue("limit").jsonObject
            val limit = Limit(x.s("id"), PeriodType.of(x.s("period"))!!, x.getValue("amount").jsonPrimitive.long, x["line_id"].str(), x["person_id"].str())
            val st = Budget.limitStatus(limit, emptyList(), lines, c.d("date"), c.d("today"), 90, dues)
            val label = c.s("_comment")
            assertEquals(label, c.getValue("consumed").jsonPrimitive.long, st.consumed)
            assertEquals(label, c.getValue("planned").jsonPrimitive.long, st.planned)
            assertEquals(label, c.getValue("remaining").jsonPrimitive.long, st.remaining)
            assertEquals(label, c.getValue("remaining_after_planned").jsonPrimitive.long, st.remainingAfterPlanned)
            assertEquals(label, c.s("state"), st.state.wire)
        }
    }

    @Test
    fun labels() {
        for (c in load("normalize.json").getValue("cases").jsonArray.map { it.jsonObject }) {
            assertEquals(c.s("input"), c.s("expected"), io.github.tgoeury.escarcelle.core.Labels.normalize(c.s("input")))
        }
    }

    @Test
    fun goals() {
        for (c in load("goals.json").getValue("cases").jsonArray.map { it.jsonObject }) {
            val p = Goals.progress(
                c.getValue("target").jsonPrimitive.long, c.dOrNull("deadline"),
                c.getValue("contributions").jsonArray.map { it.jsonPrimitive.long }, c.d("today"),
            )
            val label = c.toString()
            assertEquals(label, c.getValue("saved").jsonPrimitive.long, p.saved)
            assertEquals(label, c.getValue("remaining").jsonPrimitive.long, p.remaining)
            assertEquals(label, c.getValue("reached").jsonPrimitive.boolean, p.reached)
            assertEquals(label, c.longOrNull("months_left")?.toInt(), p.monthsLeft)
            assertEquals(label, c.longOrNull("monthly_pace"), p.monthlyPace)
            assertEquals(label, c.getValue("overdue").jsonPrimitive.boolean, p.overdue)
        }
    }

    @Test
    fun accountBalance() {
        for (c in load("account_balance.json").getValue("cases").jsonArray.map { it.jsonObject }) {
            val movements = c.getValue("movements").jsonArray.map { it.jsonObject }.map {
                Movement(it.d("date"), Direction.of(it.s("direction")), it.getValue("amount").jsonPrimitive.long)
            }
            assertEquals(
                c.s("name"),
                c.longOrNull("expected"),
                Accounts.balance(c.dOrNull("balance_date"), c.longOrNull("balance_amount"), movements, c.d("today")),
            )
        }
    }
}

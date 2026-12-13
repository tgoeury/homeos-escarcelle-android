package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.ui.budgets.spreadLimits
import org.junit.Assert.assertEquals
import org.junit.Test

/** « Appliquer aux autres périodes » : mêmes ligne et portée, montants au prorata. */
class LimitSpreadTest {
    private fun item(id: String, data: BudgetLimitData) = Item(id, data, 0L, null, false, null)

    @Test
    fun createsOrReplacesOtherPeriods() {
        val source = BudgetLimitData(budgetLineId = "food", period = "month", amount = 50000)
        val existing = listOf(
            item("y", BudgetLimitData(budgetLineId = "food", period = "year", amount = 1, active = false)),
            item("mine", BudgetLimitData(budgetLineId = "food", personId = "a", period = "quarter", amount = 1)),
            item("other", BudgetLimitData(budgetLineId = "energy", period = "quarter", amount = 1)),
        )
        assertEquals(
            listOf(
                null to BudgetLimitData(budgetLineId = "food", period = "quarter", amount = 150000),
                "y" to BudgetLimitData(budgetLineId = "food", period = "year", amount = 600000),
            ),
            spreadLimits(source, existing),
        )
    }

    @Test
    fun customAndPersonScope() {
        assertEquals(emptyList<Pair<String?, BudgetLimitData>>(),
            spreadLimits(BudgetLimitData(period = "custom", amount = 100, startsOn = "2026-07-01", endsOn = "2026-07-31"), emptyList()))
        val mine = spreadLimits(BudgetLimitData(personId = "a", period = "year", amount = 120000), emptyList())
        assertEquals(listOf("month" to 10000L, "quarter" to 30000L), mine.map { it.second.period to it.second.amount })
        assertEquals(setOf("a"), mine.map { it.second.personId }.toSet())
    }
}

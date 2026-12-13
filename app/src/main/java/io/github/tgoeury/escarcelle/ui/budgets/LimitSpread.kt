package io.github.tgoeury.escarcelle.ui.budgets

import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.Item

/**
 * « Appliquer aux autres périodes » (miroir de `pages_budget.spread_limit`) : pour chaque autre
 * période (mois, trimestre, année), la limite des mêmes ligne et portée au montant proportionnel.
 * Renvoie (identifiant de la limite existante à remplacer, ou null pour en créer une ; données).
 */
fun spreadLimits(source: BudgetLimitData, existing: List<Item<BudgetLimitData>>): List<Pair<String?, BudgetLimitData>> {
    val period = PeriodType.of(source.period) ?: return emptyList()
    return Periods.spreadTargets(period).map { target ->
        val match = existing.firstOrNull {
            it.data.budgetLineId == source.budgetLineId && it.data.personId == source.personId && it.data.period == target.wire
        }
        match?.id to BudgetLimitData(
            budgetLineId = source.budgetLineId,
            personId = source.personId,
            period = target.wire,
            amount = Periods.scaleAmount(source.amount, period, target),
        )
    }
}

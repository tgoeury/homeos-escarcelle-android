package io.github.tgoeury.escarcelle.ui

import io.github.tgoeury.escarcelle.core.Balance
import io.github.tgoeury.escarcelle.core.Budget
import io.github.tgoeury.escarcelle.core.Kind
import io.github.tgoeury.escarcelle.core.Limit
import io.github.tgoeury.escarcelle.core.LimitStatus
import io.github.tgoeury.escarcelle.core.Operation
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Settlement
import io.github.tgoeury.escarcelle.core.Sharing
import io.github.tgoeury.escarcelle.core.Window
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.SettlementData
import io.github.tgoeury.escarcelle.data.toDomain
import io.github.tgoeury.escarcelle.data.toDomainLines
import java.time.LocalDate

/** Calculs partagés par les écrans, sur les données locales (identiques au serveur, ADR-012). */
class BudgetCalc(
    val lookups: Lookups,
    operations: List<Item<OperationData>>,
    limitItems: List<Item<BudgetLimitData>>,
    val today: LocalDate = LocalDate.now(),
) {
    val ops: List<Operation> = operations.mapNotNull { it.toDomain(lookups.household, lookups.activeIds) }
    val lines = lookups.lines.toDomainLines()
    val limits: List<Limit> = limitItems.filter { it.data.active }.mapNotNull { it.toDomain() }
    private val threshold = lookups.household.alertThresholdPct

    fun consumption(window: Window, lineId: String? = null, personId: String? = null) =
        Budget.consumption(ops, lines, window, lineId, personId)

    fun status(limit: Limit, day: LocalDate = today): LimitStatus = Budget.limitStatus(limit, ops, lines, day, today, threshold)

    /** Limites (du foyer par défaut) d'une ligne, ou globales si lineId = null. */
    fun limitsOf(lineId: String?, personId: String? = null) = limits.filter { it.lineId == lineId && it.personId == personId }

    fun statusesOf(lineId: String?, day: LocalDate = today, personId: String? = null): List<LimitStatus> =
        limitsOf(lineId, personId)
            .filter { it.period != PeriodType.CUSTOM || Budget.limitWindow(it, day).contains(day) }
            .sortedBy { it.period.ordinal }
            .map { status(it, day) }

    /** Limite mensuelle globale, sinon somme des limites mensuelles des lignes parentes. */
    fun monthlyEnvelope(day: LocalDate = today): Pair<Long, Long>? {
        val month = Periods.windowFor(PeriodType.MONTH, day)
        limitsOf(null).firstOrNull { it.period == PeriodType.MONTH }?.let { s ->
            val st = status(s, day)
            return st.consumed to st.amount
        }
        val top = lookups.topLevel().mapNotNull { line -> limitsOf(line.id).firstOrNull { it.period == PeriodType.MONTH } }
        if (top.isEmpty()) return null
        val statuses = top.map { status(it, day) }
        return consumption(month) to statuses.sumOf { it.amount }
    }

    fun shareOf(personId: String, window: Window): Long = ops.filter { it.shared && window.contains(it.day) && it.weights.isNotEmpty() }
        .sumOf { op ->
            val sign = when (op.kind) {
                Kind.EXPENSE -> 1
                Kind.REFUND -> -1
                else -> 0
            }
            sign * (Sharing.splitCents(op.amount, op.weights)[personId] ?: 0)
        }

    fun balances(settlements: List<Item<SettlementData>>): Map<String, Long> = Balance.balances(
        ops,
        settlements.map { Settlement(it.data.fromPersonId, it.data.toPersonId, it.data.amount) },
        lookups.activeIds,
    )

    fun incomes(window: Window): Long = ops.filter {
        window.contains(it.day) && it.shared &&
            (it.kind == Kind.INCOME || (it.kind == Kind.TRANSFER && it.transferRole == io.github.tgoeury.escarcelle.core.TransferRole.INCOME))
    }.sumOf { it.amount }
}

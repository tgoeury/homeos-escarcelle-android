package io.github.tgoeury.escarcelle.data

import io.github.tgoeury.escarcelle.core.Allocation
import io.github.tgoeury.escarcelle.core.Direction
import io.github.tgoeury.escarcelle.core.Kind
import io.github.tgoeury.escarcelle.core.Limit
import io.github.tgoeury.escarcelle.core.Line
import io.github.tgoeury.escarcelle.core.Operation
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Planned
import io.github.tgoeury.escarcelle.core.Recurrences
import io.github.tgoeury.escarcelle.core.Sharing
import io.github.tgoeury.escarcelle.core.TransferRole
import io.github.tgoeury.escarcelle.core.Window
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.HouseholdData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.data.model.RecurringData
import java.time.LocalDate

/** Passage des objets synchronisés au modèle des calculs (`core`), comme `services/calc.py`. */
fun Item<OperationData>.toDomain(
    household: HouseholdData,
    activePersons: List<String>,
    jointAccounts: Set<String> = emptySet(),
): Operation? = try {
    val d = data
    val shares = d.shares.associate { it.personId to it.weight }
    Operation(
        id = id,
        day = LocalDate.parse(d.date),
        direction = Direction.of(d.direction),
        kind = Kind.of(d.kind),
        amount = d.amount,
        shared = d.shared,
        paidBy = d.paidBy,
        allocations = d.allocations.map { Allocation(it.budgetLineId, it.amount) },
        weights = if (d.shared && activePersons.isNotEmpty()) {
            Sharing.resolveWeights(shares, household.defaultSplit, activePersons)
        } else {
            emptyMap()
        },
        transferRole = TransferRole.of(d.transferRole),
        topupLineId = d.topupLineId,
        topupPeriod = PeriodType.of(d.topupPeriod),
        goalId = d.goalId,
        joint = d.accountId != null && d.accountId in jointAccounts,
    )
} catch (e: Exception) {
    null
}

fun List<Item<BudgetLineData>>.toDomainLines(): List<Line> = map { Line(it.id, it.data.parentId) }

fun Item<BudgetLimitData>.toDomain(): Limit? {
    val period = PeriodType.of(data.period) ?: return null
    return Limit(
        id = id,
        period = period,
        amount = data.amount,
        lineId = data.budgetLineId,
        personId = data.personId,
        startsOn = data.startsOn?.let(LocalDate::parse),
        endsOn = data.endsOn?.let(LocalDate::parse),
    )
}

/** Échéances à venir sur `window` des factures actives rattachées à une ligne (ADR-044). */
fun plannedDues(
    recurring: List<Item<RecurringData>>,
    operations: List<Item<OperationData>>,
    household: HouseholdData,
    activePersons: List<String>,
    window: Window,
    today: LocalDate,
): List<Planned> {
    val live = recurring.filter { it.data.active && it.data.budgetLineId != null }
    if (live.isEmpty()) return emptyList()
    val paid = operations.filter { it.data.recurringId != null }
        .groupBy({ it.data.recurringId!! }, { runCatching { LocalDate.parse(it.data.date) }.getOrNull() })
        .mapValues { (_, days) -> days.filterNotNull() }
    val weights = if (activePersons.isNotEmpty()) Sharing.resolveWeights(null, household.defaultSplit, activePersons) else emptyMap()
    return live.flatMap { r ->
        val d = r.data
        val anchor = runCatching { LocalDate.parse(d.anchorDate) }.getOrNull() ?: return@flatMap emptyList()
        val end = d.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        Recurrences.pending(anchor, Recurrences.Frequency.of(d.frequency), end, paid[r.id].orEmpty(), window, today)
            .map { day -> Planned(day, d.budgetLineId!!, d.amount, d.shared, if (d.shared) weights else emptyMap()) }
    }
}

fun List<Item<PersonData>>.activeIds(): List<String> = filter { it.data.active }.map { it.id }

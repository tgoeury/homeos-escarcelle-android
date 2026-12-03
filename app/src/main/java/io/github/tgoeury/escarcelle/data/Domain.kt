package io.github.tgoeury.escarcelle.data

import io.github.tgoeury.escarcelle.core.Allocation
import io.github.tgoeury.escarcelle.core.Direction
import io.github.tgoeury.escarcelle.core.Kind
import io.github.tgoeury.escarcelle.core.Limit
import io.github.tgoeury.escarcelle.core.Line
import io.github.tgoeury.escarcelle.core.Operation
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Sharing
import io.github.tgoeury.escarcelle.core.TransferRole
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.HouseholdData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.PersonData
import java.time.LocalDate

/** Passage des objets synchronisés au modèle des calculs (`core`), comme `services/calc.py`. */
fun Item<OperationData>.toDomain(household: HouseholdData, activePersons: List<String>): Operation? = try {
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

fun List<Item<PersonData>>.activeIds(): List<String> = filter { it.data.active }.map { it.id }

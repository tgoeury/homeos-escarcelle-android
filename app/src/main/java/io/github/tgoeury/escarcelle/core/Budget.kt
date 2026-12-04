package io.github.tgoeury.escarcelle.core

import java.time.LocalDate

/**
 * Miroir de `domain/budget.py` (specifications.md § 5) : seules les opérations partagées
 * comptent ; consommation = dépenses − remboursements, sous-lignes incluses ; une limite d'une
 * personne compte sa quote-part ; une rallonge augmente la limite du foyer visée pour sa période ;
 * les échéances à venir des factures sont comptées à part (`planned`, ADR-044).
 */
enum class Direction(val wire: String) {
    IN("in"), OUT("out");

    companion object {
        fun of(wire: String): Direction = entries.first { it.wire == wire }
    }
}

enum class Kind(val wire: String) {
    EXPENSE("expense"), REFUND("refund"), INCOME("income"), TRANSFER("transfer");

    companion object {
        fun of(wire: String): Kind = entries.first { it.wire == wire }
    }
}

enum class TransferRole(val wire: String) {
    INCOME("income"), TOPUP("topup"), NEUTRAL("neutral"), GOAL("goal");

    companion object {
        fun of(wire: String?): TransferRole? = entries.firstOrNull { it.wire == wire }
    }
}

enum class LimitState(val wire: String) { OK("ok"), WARNING("warning"), EXCEEDED("exceeded") }

data class Line(val id: String, val parentId: String? = null)

data class Allocation(val lineId: String, val amount: Long)

data class Operation(
    val id: String,
    val day: LocalDate,
    val direction: Direction,
    val kind: Kind,
    val amount: Long,
    val shared: Boolean = true,
    val paidBy: String? = null,
    val allocations: List<Allocation> = emptyList(),
    val weights: Map<String, Int> = emptyMap(),
    val transferRole: TransferRole? = null,
    val topupLineId: String? = null,
    val topupPeriod: PeriodType? = null,
    val goalId: String? = null,
    /** Payée depuis un compte joint en mode « compte joint » : hors équilibre (ADR-045). */
    val joint: Boolean = false,
)

/** Échéance d'une facture pas encore payée (ADR-044) ; `weights` résolus, vides si non partagée. */
data class Planned(
    val day: LocalDate,
    val lineId: String,
    val amount: Long,
    val shared: Boolean = true,
    val weights: Map<String, Int> = emptyMap(),
)

data class Limit(
    val id: String,
    val period: PeriodType,
    val amount: Long,
    val lineId: String? = null,
    val personId: String? = null,
    val startsOn: LocalDate? = null,
    val endsOn: LocalDate? = null,
)

data class LimitStatus(
    val limitId: String,
    val window: Window,
    val consumed: Long,
    val baseAmount: Long,
    val topup: Long,
    val state: LimitState,
    val projected: Long?,
    val planned: Long = 0,
) {
    val amount: Long get() = baseAmount + topup
    val remaining: Long get() = amount - consumed
    /** Reste une fois payées les échéances à venir de la période. */
    val remainingAfterPlanned: Long get() = amount - consumed - planned
    val ratio: Float get() = if (amount <= 0) (if (consumed > 0) 1f else 0f) else consumed.toFloat() / amount
    val plannedRatio: Float get() = if (amount <= 0) 0f else planned.toFloat() / amount
}

object Budget {
    fun descendants(lines: Collection<Line>, lineId: String): Set<String> {
        val children = lines.filter { it.parentId != null }.groupBy({ it.parentId!! }, { it.id })
        val found = mutableSetOf<String>()
        val stack = ArrayDeque(listOf(lineId))
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (found.add(current)) stack.addAll(children[current].orEmpty())
        }
        return found
    }

    fun consumption(
        operations: Iterable<Operation>,
        lines: Collection<Line>,
        window: Window,
        lineId: String? = null,
        personId: String? = null,
    ): Long {
        val covered = lineId?.let { descendants(lines, it) }
        var total = 0L
        for (op in operations) {
            if (!op.shared || !window.contains(op.day)) continue
            val sign = when (op.kind) {
                Kind.EXPENSE -> 1
                Kind.REFUND -> -1
                else -> continue
            }
            for (alloc in op.allocations) {
                if (covered != null && alloc.lineId !in covered) continue
                val part = if (personId == null) {
                    alloc.amount
                } else if (op.weights.isNotEmpty()) {
                    Sharing.splitCents(alloc.amount, op.weights)[personId] ?: 0
                } else {
                    0
                }
                total += sign * part
            }
        }
        return total
    }

    /** Échéances à venir sur la fenêtre ; mêmes règles que `consumption` (partagées seulement). */
    fun planned(
        dues: Iterable<Planned>,
        lines: Collection<Line>,
        window: Window,
        lineId: String? = null,
        personId: String? = null,
    ): Long {
        val covered = lineId?.let { descendants(lines, it) }
        var total = 0L
        for (due in dues) {
            if (!due.shared || !window.contains(due.day)) continue
            if (covered != null && due.lineId !in covered) continue
            total += when {
                personId == null -> due.amount
                due.weights.isNotEmpty() -> Sharing.splitCents(due.amount, due.weights)[personId] ?: 0
                else -> 0
            }
        }
        return total
    }

    fun topups(operations: Iterable<Operation>, window: Window, period: PeriodType, lineId: String?): Long =
        operations.filter {
            it.kind == Kind.TRANSFER && it.direction == Direction.IN && it.transferRole == TransferRole.TOPUP &&
                it.topupPeriod == period && it.topupLineId == lineId && window.contains(it.day)
        }.sumOf { it.amount }

    fun limitWindow(limit: Limit, day: LocalDate): Window =
        if (limit.period == PeriodType.CUSTOM) {
            Periods.customWindow(
                requireNotNull(limit.startsOn) { "limite personnalisée sans dates" },
                requireNotNull(limit.endsOn) { "limite personnalisée sans dates" },
            )
        } else {
            Periods.windowFor(limit.period, day)
        }

    fun limitStatus(
        limit: Limit,
        operations: List<Operation>,
        lines: Collection<Line>,
        day: LocalDate,
        today: LocalDate,
        alertThresholdPct: Int = 90,
        dues: List<Planned> = emptyList(),
    ): LimitStatus {
        val window = limitWindow(limit, day)
        val consumed = consumption(operations, lines, window, limit.lineId, limit.personId)
        val topup = if (limit.personId == null) topups(operations, window, limit.period, limit.lineId) else 0
        val amount = limit.amount + topup
        val state = when {
            consumed > amount -> LimitState.EXCEEDED
            consumed * 100 >= amount * alertThresholdPct && consumed > 0 -> LimitState.WARNING
            else -> LimitState.OK
        }
        val elapsed = Periods.elapsedDays(window, today)
        val projected = elapsed?.let { Periods.divRound(consumed * window.days, it) }
        val upcoming = planned(dues, lines, window, limit.lineId, limit.personId)
        return LimitStatus(limit.id, window, consumed, limit.amount, topup, state, projected, upcoming)
    }
}

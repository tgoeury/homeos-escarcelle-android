package io.github.tgoeury.escarcelle.core

import java.time.LocalDate

/** Miroir de `domain/goals.py` : progression d'un objectif et rythme mensuel conseillé. */
data class GoalProgress(
    val saved: Long,
    val target: Long,
    val remaining: Long,
    val reached: Boolean,
    val monthsLeft: Int?,
    val monthlyPace: Long?,
    val overdue: Boolean,
) {
    val ratio: Float get() = if (target <= 0) 0f else (saved.toFloat() / target).coerceIn(0f, 1f)
}

object Goals {
    fun monthsUntil(today: LocalDate, deadline: LocalDate): Int {
        var months = (deadline.year - today.year) * 12 + (deadline.monthValue - today.monthValue)
        if (deadline.dayOfMonth >= today.dayOfMonth) months += 1
        return maxOf(1, months)
    }

    fun progress(target: Long, deadline: LocalDate?, contributions: Iterable<Long>, today: LocalDate): GoalProgress {
        val saved = contributions.sum()
        val remaining = maxOf(0, target - saved)
        val reached = saved >= target
        if (deadline == null || reached) return GoalProgress(saved, target, remaining, reached, null, null, false)
        if (deadline.isBefore(today)) return GoalProgress(saved, target, remaining, false, 0, null, true)
        val months = monthsUntil(today, deadline)
        val pace = -Math.floorDiv(-remaining, months.toLong())
        return GoalProgress(saved, target, remaining, false, months, pace, false)
    }
}

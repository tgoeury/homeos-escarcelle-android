package io.github.tgoeury.escarcelle.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Miroir de `domain/periods.py` : semaine du lundi au dimanche, mois/trimestre/année civils. */
enum class PeriodType(val wire: String) {
    WEEK("week"), MONTH("month"), QUARTER("quarter"), YEAR("year"), CUSTOM("custom");

    companion object {
        fun of(wire: String?): PeriodType? = entries.firstOrNull { it.wire == wire }
    }
}

/** Intervalle de dates semi-ouvert [start, end). */
data class Window(val start: LocalDate, val end: LocalDate) {
    init {
        require(end.isAfter(start)) { "fenêtre vide : $start → $end" }
    }

    fun contains(day: LocalDate): Boolean = !day.isBefore(start) && day.isBefore(end)
    val days: Long get() = ChronoUnit.DAYS.between(start, end)
    val lastDay: LocalDate get() = end.minusDays(1)
}

object Periods {
    private fun addMonths(firstOfMonth: LocalDate, months: Long): LocalDate =
        firstOfMonth.withDayOfMonth(1).plusMonths(months)

    fun windowFor(period: PeriodType, day: LocalDate): Window = when (period) {
        PeriodType.WEEK -> {
            val start = day.minusDays((day.dayOfWeek.value - 1).toLong())
            Window(start, start.plusDays(7))
        }
        PeriodType.MONTH -> {
            val start = day.withDayOfMonth(1)
            Window(start, addMonths(start, 1))
        }
        PeriodType.QUARTER -> {
            val start = LocalDate.of(day.year, 3 * ((day.monthValue - 1) / 3) + 1, 1)
            Window(start, addMonths(start, 3))
        }
        PeriodType.YEAR -> Window(LocalDate.of(day.year, 1, 1), LocalDate.of(day.year + 1, 1, 1))
        PeriodType.CUSTOM -> throw IllegalArgumentException("une période personnalisée n'a pas de fenêtre calendaire")
    }

    fun shift(window: Window, period: PeriodType, steps: Long): Window = when (period) {
        PeriodType.CUSTOM -> Window(window.start.plusDays(window.days * steps), window.end.plusDays(window.days * steps))
        PeriodType.WEEK -> Window(window.start.plusDays(7 * steps), window.end.plusDays(7 * steps))
        else -> {
            val months = when (period) {
                PeriodType.MONTH -> 1L
                PeriodType.QUARTER -> 3L
                else -> 12L
            }
            val start = addMonths(window.start, months * steps)
            Window(start, addMonths(start, months))
        }
    }

    fun customWindow(startsOn: LocalDate, endsOn: LocalDate): Window = Window(startsOn, endsOn.plusDays(1))

    /** Jours écoulés, aujourd'hui compris ; null si la fenêtre n'a pas commencé. */
    fun elapsedDays(window: Window, today: LocalDate): Long? {
        if (today.isBefore(window.start)) return null
        return minOf(window.days, ChronoUnit.DAYS.between(window.start, today) + 1)
    }

    /** Division arrondie au plus proche, demi-unité éloignée de zéro (identique au serveur). */
    /** Nombre de périodes par an : base des conversions d'une limite (miroir de `PER_YEAR`). */
    private val perYear = mapOf(PeriodType.WEEK to 52L, PeriodType.MONTH to 12L, PeriodType.QUARTER to 4L, PeriodType.YEAR to 1L)

    /** Montant d'une limite ramené d'une période à une autre, via l'année, arrondi au centime. */
    fun scaleAmount(amount: Long, source: PeriodType, target: PeriodType): Long =
        divRound(amount * perYear.getValue(source), perYear.getValue(target))

    /** Périodes remplies par « Appliquer aux autres périodes » : mois, trimestre, année, sauf l'origine. */
    fun spreadTargets(source: PeriodType): List<PeriodType> =
        if (source == PeriodType.CUSTOM) emptyList()
        else listOf(PeriodType.MONTH, PeriodType.QUARTER, PeriodType.YEAR).filter { it != source }

    fun divRound(numerator: Long, denominator: Long): Long {
        val sign = if ((numerator < 0) != (denominator < 0)) -1 else 1
        val n = Math.abs(numerator)
        val d = Math.abs(denominator)
        return sign * ((2 * n + d) / (2 * d))
    }
}

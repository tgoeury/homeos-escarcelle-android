package io.github.tgoeury.escarcelle.core

import java.time.LocalDate

/** Échéances des factures et abonnements (A-09, ADR-019). */
object Recurrences {
    enum class Frequency(val wire: String, val period: PeriodType) {
        WEEKLY("weekly", PeriodType.WEEK),
        MONTHLY("monthly", PeriodType.MONTH),
        QUARTERLY("quarterly", PeriodType.QUARTER),
        YEARLY("yearly", PeriodType.YEAR);

        companion object {
            fun of(wire: String): Frequency = entries.firstOrNull { it.wire == wire } ?: MONTHLY
        }
    }

    /** k-ième échéance, calculée depuis l'ancre (le 31 donne le 28/29 février puis le 31 mars). */
    fun nth(anchor: LocalDate, frequency: Frequency, k: Long): LocalDate = when (frequency) {
        Frequency.WEEKLY -> anchor.plusWeeks(k)
        Frequency.MONTHLY -> anchor.plusMonths(k)
        Frequency.QUARTERLY -> anchor.plusMonths(3 * k)
        Frequency.YEARLY -> anchor.plusYears(k)
    }

    fun occurrences(anchor: LocalDate, frequency: Frequency, end: LocalDate?, window: Window): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var k = 0L
        while (true) {
            val d = nth(anchor, frequency, k++)
            if (!d.isBefore(window.end) || (end != null && d.isAfter(end))) break
            if (!d.isBefore(window.start)) out += d
            if (k > 10_000) break
        }
        return out
    }

    /** Prochaine échéance à partir de `from` (incluse), ou null si l'échéancier est terminé. */
    fun next(anchor: LocalDate, frequency: Frequency, end: LocalDate?, from: LocalDate): LocalDate? {
        var k = 0L
        while (k < 10_000) {
            val d = nth(anchor, frequency, k++)
            if (end != null && d.isAfter(end)) return null
            if (!d.isBefore(from)) return d
        }
        return null
    }

    /**
     * Échéances de la fenêtre encore à payer (ADR-044) : payée si une opération liée tombe dans
     * sa période de facturation ; non payée, elle reste à venir jusqu'à la fin de cette période.
     */
    fun pending(anchor: LocalDate, frequency: Frequency, end: LocalDate?, paidDays: Collection<LocalDate>, window: Window, today: LocalDate): List<LocalDate> =
        occurrences(anchor, frequency, end, window).filter { d ->
            val billing = billingWindow(frequency, d)
            billing.end.isAfter(today) && paidDays.none { billing.contains(it) }
        }

    /** Période de facturation d'une échéance : elle est payée si une opération liée y tombe. */
    fun billingWindow(frequency: Frequency, occurrence: LocalDate): Window = Periods.windowFor(frequency.period, occurrence)

    /** Équivalent mensuel, pour le total « chaque mois ». */
    fun monthlyEquivalent(amount: Long, frequency: Frequency): Long = when (frequency) {
        Frequency.WEEKLY -> amount * 52 / 12
        Frequency.MONTHLY -> amount
        Frequency.QUARTERLY -> amount / 3
        Frequency.YEARLY -> amount / 12
    }
}

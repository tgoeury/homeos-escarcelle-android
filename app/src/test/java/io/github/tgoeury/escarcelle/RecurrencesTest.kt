package io.github.tgoeury.escarcelle

import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Recurrences
import io.github.tgoeury.escarcelle.core.Recurrences.Frequency
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecurrencesTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun endOfMonthDoesNotDrift() {
        val anchor = d("2026-01-31")
        assertEquals(listOf(d("2026-02-28")), Recurrences.occurrences(anchor, Frequency.MONTHLY, null, Periods.windowFor(PeriodType.MONTH, d("2026-02-10"))))
        assertEquals(listOf(d("2026-03-31")), Recurrences.occurrences(anchor, Frequency.MONTHLY, null, Periods.windowFor(PeriodType.MONTH, d("2026-03-10"))))
    }

    @Test
    fun weeklyAndEndDate() {
        val month = Periods.windowFor(PeriodType.MONTH, d("2026-11-01"))
        assertEquals(5, Recurrences.occurrences(d("2026-11-02"), Frequency.WEEKLY, null, month).size) // 2, 9, 16, 23, 30
        assertEquals(2, Recurrences.occurrences(d("2026-11-02"), Frequency.WEEKLY, d("2026-11-10"), month).size)
        assertEquals(emptyList<LocalDate>(), Recurrences.occurrences(d("2026-12-05"), Frequency.MONTHLY, null, month))
    }

    @Test
    fun nextAndEquivalent() {
        assertEquals(d("2026-12-05"), Recurrences.next(d("2026-01-05"), Frequency.MONTHLY, null, d("2026-11-24")))
        assertEquals(null, Recurrences.next(d("2026-01-05"), Frequency.MONTHLY, d("2026-06-30"), d("2026-11-24")))
        assertEquals(10000L, Recurrences.monthlyEquivalent(120000, Frequency.YEARLY))
        assertEquals(4333L, Recurrences.monthlyEquivalent(1000, Frequency.WEEKLY))
    }
}

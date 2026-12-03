package io.github.tgoeury.escarcelle.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Window
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.budgets.BudgetsViewModel
import io.github.tgoeury.escarcelle.ui.budgets.periodLabel
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.ProgressBar
import io.github.tgoeury.escarcelle.ui.components.SectionTitle
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.currentLocale
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(nav: Navigator) {
    val vm = appViewModel { BudgetsViewModel(it) }
    val calc by vm.calc.collectAsState()
    val c = calc ?: return
    val p = LocalPalette.current
    val money = rememberMoney(c.lookups.household.currency)
    val locale = currentLocale()
    var period by rememberSaveable { mutableStateOf(PeriodType.MONTH) }
    var custom by remember { mutableStateOf<Window?>(null) }
    var picking by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val current = custom ?: Periods.windowFor(period, today)
    val history = if (custom != null) listOf(current) else (5 downTo 0).map { Periods.shift(current, period, -it.toLong()) }
    val previous = if (custom != null) Periods.shift(current, PeriodType.CUSTOM, -1) else Periods.shift(current, period, -1)
    val spent = c.consumption(current)
    val prevSpent = c.consumption(previous)
    val envelope = c.limitsOf(null).firstOrNull { it.period == period }?.amount
        ?: c.lookups.topLevel().mapNotNull { line -> c.limitsOf(line.id).firstOrNull { it.period == period }?.amount }.sum().takeIf { it > 0 }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        Text(stringResource(R.string.tab_insights), style = MaterialTheme.typography.headlineMedium, color = p.text)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(
                listOf(PeriodType.MONTH to stringResource(R.string.period_month), PeriodType.QUARTER to stringResource(R.string.period_quarter_short),
                    PeriodType.YEAR to stringResource(R.string.period_year)),
                if (custom == null) period else PeriodType.CUSTOM, { period = it; custom = null },
            )
            GhostButton(stringResource(R.string.period_custom_short), icon = R.drawable.ph_calendar_blank, onClick = { picking = true })
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Muted(if (custom != null) periodLabel(PeriodType.CUSTOM, current) else stringResource(R.string.insights_last_six))
            Text(
                when {
                    envelope != null && spent > envelope -> stringResource(R.string.insights_over_budget)
                    prevSpent > 0 -> stringResource(
                        if (spent <= prevSpent) R.string.insights_less_than_previous else R.string.insights_more_than_previous,
                        money.format(Math.abs(prevSpent - spent), false),
                    )
                    else -> money.format(spent)
                },
                color = p.text, fontSize = 15.sp,
            )
            if (history.size > 1) {
                val values = history.map { c.consumption(it) }
                val max = (values + listOfNotNull(envelope)).maxOrNull()?.coerceAtLeast(1) ?: 1
                Canvas(Modifier.fillMaxWidth().height(160.dp).padding(top = 12.dp)) {
                    val gap = 14.dp.toPx()
                    val barW = (size.width - gap * (values.size - 1)) / values.size
                    values.forEachIndexed { i, v ->
                        val h = size.height * v.coerceAtLeast(0) / max
                        val last = i == values.lastIndex
                        val color = when {
                            last -> p.accent
                            envelope != null && v > envelope -> p.faint
                            else -> p.track
                        }
                        drawRoundRect(color, Offset(i * (barW + gap), size.height - h), Size(barW, h), CornerRadius(4.dp.toPx()))
                    }
                    if (envelope != null) {
                        val y = size.height * (1 - envelope.toFloat() / max)
                        drawLine(p.muted, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    history.forEachIndexed { i, w ->
                        Text(
                            when (period) {
                                PeriodType.MONTH -> w.start.format(DateTimeFormatter.ofPattern("LLL", locale))
                                PeriodType.QUARTER -> "T${(w.start.monthValue - 1) / 3 + 1}"
                                else -> w.start.year.toString()
                            },
                            Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp,
                            color = if (i == history.lastIndex) p.text else p.muted,
                        )
                    }
                }
                if (envelope != null) Muted(stringResource(R.string.insights_budget_line, money.format(envelope, false)), size = 11)
            }
        }

        // Où est parti l'argent
        val breakdown = c.lookups.topLevel().map { it to c.consumption(current, it.id) }.filter { it.second != 0L }.sortedByDescending { it.second }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(stringResource(R.string.insights_where))
            if (breakdown.isEmpty()) Muted(stringResource(R.string.activity_empty))
            val top = breakdown.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
            breakdown.forEach { (line, value) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(line.data.name, Modifier.width(110.dp), fontSize = 13.sp, color = p.text, maxLines = 1)
                    ProgressBar(value.toFloat() / top, Modifier.weight(1f), height = 8.dp, color = p.accent.copy(alpha = 0.8f))
                    AmountLabel(money.format(value, false), Modifier.width(72.dp), size = 13)
                }
            }
        }

        // Comparaison avec la période précédente
        val changes = c.lookups.topLevel().map { line -> Triple(line, c.consumption(current, line.id), c.consumption(previous, line.id)) }
            .filter { it.third > 0 || it.second > 0 }.sortedByDescending { Math.abs(it.second - it.third) }.take(3)
        if (changes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.insights_versus_previous))
                changes.forEach { (line, now, before) ->
                    val delta = now - before
                    NCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PhIcon(if (delta > 0) R.drawable.ph_trend_up else R.drawable.ph_trend_down, tint = if (delta > 0) p.accentHigh else p.muted, size = 18.dp)
                            Text(
                                line.data.name + if (before > 0) " " + stringResource(if (delta > 0) R.string.insights_up else R.string.insights_down, Math.abs(delta * 100 / before)) else "",
                                Modifier.weight(1f), fontSize = 14.sp, color = p.text,
                            )
                            Text((if (delta > 0) "+" else "−") + money.format(Math.abs(delta), false), fontSize = 13.sp, color = if (delta > 0) p.accentHigh else p.muted)
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NCard(Modifier.weight(1f)) {
                Muted(stringResource(R.string.insights_incomes), size = 11)
                AmountLabel(money.format(c.incomes(current), false), size = 18)
            }
            NCard(Modifier.weight(1f)) {
                Muted(stringResource(R.string.insights_net_spent), size = 11)
                AmountLabel(money.format(spent, false), size = 18)
            }
        }
    }

    if (picking) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    val s = state.selectedStartDateMillis
                    val e = state.selectedEndDateMillis
                    if (s != null && e != null) {
                        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        custom = Periods.customWindow(d(s), d(e))
                    }
                    picking = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DateRangePicker(state, Modifier.height(480.dp)) }
    }
}

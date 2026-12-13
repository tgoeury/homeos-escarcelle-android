package io.github.tgoeury.escarcelle.ui.budgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.LimitState
import io.github.tgoeury.escarcelle.core.LimitStatus
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Window
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.ui.BudgetCalc
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.Routes
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.FadingRule
import io.github.tgoeury.escarcelle.ui.components.IconTile
import io.github.tgoeury.escarcelle.ui.components.Kicker
import io.github.tgoeury.escarcelle.ui.components.MoneyFormat
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.ProgressBar
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.goals.GoalsList
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.shape
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Identifiant de pseudo-ligne pour les limites globales dans l'écran de détail. */
const val GLOBAL_LINE = "global"

class BudgetsViewModel(c: AppContainer) : ViewModel() {
    val calc: StateFlow<BudgetCalc?> = combine(lookupsFlow(c), c.repository.operations, c.repository.limits, c.repository.recurring) { l, o, lim, r ->
        BudgetCalc(l, o, lim, recurring = r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun periodLabel(period: PeriodType, window: Window): String {
    val locale = io.github.tgoeury.escarcelle.ui.components.currentLocale()
    val short = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return when (period) {
        PeriodType.MONTH -> window.start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.uppercase() }
        PeriodType.YEAR -> window.start.year.toString()
        PeriodType.QUARTER -> "T${(window.start.monthValue - 1) / 3 + 1} ${window.start.year}"
        else -> "${window.start.format(short)} – ${window.lastDay.format(short)}"
    }
}

@Composable
fun BudgetsScreen(nav: Navigator) {
    val vm = appViewModel { BudgetsViewModel(it) }
    val calc by vm.calc.collectAsState()
    var segment by rememberSaveable { mutableStateOf("spending") }
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (segment == "goals") R.string.goals_title else R.string.tab_budgets), style = MaterialTheme.typography.headlineMedium, color = p.text)
            Segmented(listOf("spending" to stringResource(R.string.budgets_spending), "goals" to stringResource(R.string.goals_title)), segment, { segment = it })
        }
        if (segment == "goals") {
            GoalsList(nav)
        } else {
            calc?.let { SpendingView(it, nav) }
        }
    }
}

@Composable
private fun SpendingView(calc: BudgetCalc, nav: Navigator) {
    val p = LocalPalette.current
    val lookups = calc.lookups
    val money = rememberMoney(lookups.household.currency)
    var period by rememberSaveable { mutableStateOf(PeriodType.MONTH) }
    var offset by rememberSaveable { mutableStateOf(0L) }
    var person by rememberSaveable { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    val window = Periods.shift(Periods.windowFor(period, today), period, offset)
    val day = if (window.contains(today)) today else window.start

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Segmented(
            listOf(PeriodType.WEEK to stringResource(R.string.period_week), PeriodType.MONTH to stringResource(R.string.period_month),
                PeriodType.QUARTER to stringResource(R.string.period_quarter), PeriodType.YEAR to stringResource(R.string.period_year)),
            period, { period = it; offset = 0 },
        )
        if (lookups.activePersons.size > 1) {
            Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.scope_household)) +
                lookups.activePersons.map { it.id to it.data.name }, person, { person = it })
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        PhIcon(R.drawable.ph_caret_left, tint = p.muted, modifier = Modifier.clip(p.shape(8.dp)).clickable { offset-- }.padding(8.dp))
        Text(periodLabel(period, window), color = p.text, style = MaterialTheme.typography.titleSmall)
        PhIcon(R.drawable.ph_caret_right, tint = if (offset < 0) p.muted else p.track,
            modifier = Modifier.clip(p.shape(8.dp)).clickable(enabled = offset < 0) { offset++ }.padding(8.dp))
    }

    // Synthèse : limites globales de cette période, sinon somme des lignes parentes.
    val globals = calc.statusesOf(null, day, person).filter { calc.limitsOf(null, person).any { l -> l.id == it.limitId && l.period == period } }
    val lineStatuses = lookups.topLevel().associate { line ->
        line.id to calc.limitsOf(line.id, person).firstOrNull { it.period == period }?.let { calc.status(it, day) }
    }
    val consumed = calc.consumption(window, null, person)
    val envelope = globals.firstOrNull()?.amount ?: lineStatuses.values.filterNotNull().sumOf { it.amount }.takeIf { it > 0 }
    NCard(Modifier.fillMaxWidth().padding(top = 4.dp), onClick = { nav.go(Routes.line(GLOBAL_LINE)) }) {
        Kicker(periodLabel(period, window))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AmountLabel(money.format(consumed, false), size = 28, weight = FontWeight.Medium)
            if (envelope != null) Muted(stringResource(R.string.home_of, money.format(envelope, false)), size = 14)
        }
        val planned = calc.planned(window, null, person)
        if (envelope != null) ProgressBar(if (envelope > 0) consumed.toFloat() / envelope else 1f, color = if (consumed > envelope) p.alert else p.accent,
            planned = if (envelope > 0) planned.toFloat() / envelope else 0f)
        val over = (globals + lineStatuses.values.filterNotNull()).count { it.state == LimitState.EXCEEDED }
        Muted(
            (if (over > 0) stringResource(R.string.budgets_over_count, over) else stringResource(R.string.budgets_all_within)) +
                if (window.contains(today)) " · " + stringResource(R.string.budgets_days_left, window.days - (Periods.elapsedDays(window, today) ?: 0)) else "",
            size = 12,
        )
    }

    // Total : consommé des lignes parentes (il inclut leurs sous-lignes) ; limite de chaque ligne
    // parente, ou à défaut somme des limites de ses sous-lignes (comme le dashboard).
    var totalConsumed = 0L
    var totalLimit = 0L
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lookups.topLevel().forEach { line ->
            val st = lineStatuses[line.id]
            val consumedLine = calc.consumption(window, line.id, person)
            LineRow(line, st, consumedLine, money) { nav.go(Routes.line(line.id)) }
            totalConsumed += st?.consumed ?: consumedLine
            var childLimits = 0L
            lookups.children(line.id).forEach { child ->
                val cst = calc.limitsOf(child.id, person).firstOrNull { it.period == period }?.let { calc.status(it, day) }
                val c = calc.consumption(window, child.id, person)
                childLimits += cst?.amount ?: 0L
                Row(Modifier.padding(start = 24.dp)) { LineRow(child, cst, c, money, small = true) { nav.go(Routes.line(child.id)) } }
            }
            totalLimit += st?.amount ?: childLimits
        }
        FadingRule(Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.budgets_total), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text)
            Row {
                AmountLabel(money.format(totalConsumed, false), weight = FontWeight.Medium)
                if (totalLimit > 0) Muted(" / " + money.format(totalLimit, false), size = 14)
            }
        }
    }
    Muted(stringResource(R.string.budgets_hint), size = 12)
}

@Composable
private fun LineRow(line: Item<BudgetLineData>, status: LimitStatus?, consumed: Long, money: MoneyFormat, small: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(p.shape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconTile(line.data.icon, size = if (small) 30.dp else 38.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(line.data.name, fontSize = if (small) 13.sp else 14.sp, color = p.text)
                Row {
                    AmountLabel(money.format(if (status != null) status.consumed else consumed, false))
                    if (status != null) Muted(" / " + money.format(status.amount, false), size = 14)
                }
            }
            if (status != null) {
                ProgressBar(status.ratio, height = 4.dp, color = if (status.state == LimitState.EXCEEDED) p.alert else p.accent,
                    planned = status.plannedRatio)
                val trending = status.projected != null && status.projected > status.amount && status.consumed < status.amount
                Text(
                    when {
                        status.state == LimitState.EXCEEDED -> stringResource(R.string.over_by, money.format(-status.remaining, false))
                        trending -> stringResource(R.string.left_amount, money.format(status.remaining, false)) + " · " + stringResource(R.string.trending_over)
                        else -> stringResource(R.string.left_amount, money.format(status.remaining, false))
                    },
                    fontSize = 12.sp, color = if (status.state == LimitState.OK && !trending) p.muted else p.alert,
                )
            }
        }
        PhIcon(R.drawable.ph_caret_right, tint = p.faint, size = 16.dp)
    }
}


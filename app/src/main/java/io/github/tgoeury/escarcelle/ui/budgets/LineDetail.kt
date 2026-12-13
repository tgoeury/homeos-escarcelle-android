package io.github.tgoeury.escarcelle.ui.budgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.LimitState
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.ui.BudgetCalc
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.Avatar
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Kicker
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.OperationRow
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.ProgressBar
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.shape
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class LineDetailUi(val calc: BudgetCalc? = null, val limits: List<Item<BudgetLimitData>> = emptyList(), val ops: List<Item<OperationData>> = emptyList())

class LineDetailViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<LineDetailUi> = combine(lookupsFlow(c), c.repository.operations, c.repository.limits, c.repository.recurring) { l, o, lim, r ->
        LineDetailUi(BudgetCalc(l, o, lim, recurring = r), lim, o)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LineDetailUi())

    fun saveLimit(data: BudgetLimitData, id: String?) = viewModelScope.launch {
        c.repository.save(Entity.BUDGET_LIMIT, data, BudgetLimitData.serializer(), id)
    }

    /** Enregistre la limite puis remplit les autres périodes au prorata (mêmes ligne et portée). */
    fun saveLimitAndSpread(data: BudgetLimitData, id: String?) = viewModelScope.launch {
        c.repository.save(Entity.BUDGET_LIMIT, data, BudgetLimitData.serializer(), id)
        for ((otherId, other) in spreadLimits(data, ui.value.limits)) {
            c.repository.save(Entity.BUDGET_LIMIT, other, BudgetLimitData.serializer(), otherId)
        }
    }

    fun deleteLimit(id: String) = viewModelScope.launch { c.repository.delete(Entity.BUDGET_LIMIT, id) }
}

@Composable
fun LineDetailScreen(nav: Navigator, lineId: String) {
    val vm = appViewModel(key = "line-$lineId") { LineDetailViewModel(it) }
    val ui by vm.ui.collectAsState()
    val calc = ui.calc ?: return
    val lookups = calc.lookups
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    val global = lineId == GLOBAL_LINE
    val line = lookups.line(lineId)
    if (!global && line == null) return
    val key: String? = if (global) null else lineId
    val today = LocalDate.now()
    val month = Periods.windowFor(PeriodType.MONTH, today)
    var editing by remember { mutableStateOf<Pair<String?, BudgetLimitData>?>(null) }
    val covered = if (global) null else io.github.tgoeury.escarcelle.core.Budget.descendants(calc.lines, lineId)
    val monthOps = ui.ops.filter { op ->
        val d = LocalDate.parse(op.data.date)
        month.contains(d) && (covered == null || op.data.allocations.any { it.budgetLineId in covered })
    }.sortedByDescending { it.data.date }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        GhostButton(stringResource(R.string.tab_budgets), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(p.shape(14.dp)).background(p.accentContainer), contentAlignment = Alignment.Center) {
                PhIcon(if (global) "ph-wallet" else line?.data?.icon, tint = p.onAccentContainer, size = 24.dp)
            }
            Column {
                Text(if (global) stringResource(R.string.limits_global_title) else line!!.data.name, style = MaterialTheme.typography.headlineMedium, color = p.text)
                Muted(stringResource(R.string.line_entries_month, monthOps.size))
            }
        }

        // Une carte par limite : les limites d'une ligne sont indépendantes (ADR-017).
        val limits = ui.limits.filter { it.data.budgetLineId == key && it.data.active }
            .sortedWith(compareBy({ it.data.personId != null }, { PeriodType.of(it.data.period)?.ordinal }))
        if (limits.isEmpty()) Muted(stringResource(R.string.limits_none), size = 14)
        limits.forEach { item ->
            val limit = calc.limits.firstOrNull { it.id == item.id } ?: return@forEach
            val inWindow = limit.period != PeriodType.CUSTOM || io.github.tgoeury.escarcelle.core.Budget.limitWindow(limit, today).contains(today)
            val st = calc.status(limit, if (inWindow) today else limit.startsOn ?: today)
            NCard(Modifier.fillMaxWidth(), onClick = { editing = item.id to item.data }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Kicker(periodName(limit.period) + (item.data.personId?.let { " · " + lookups.personName(it) } ?: ""))
                    PhIcon(R.drawable.ph_pencil_simple, tint = p.faint, size = 14.dp)
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountLabel(money.format(st.consumed, false), size = 28, weight = FontWeight.Medium)
                    Muted(stringResource(R.string.home_of, money.format(st.amount, false)), size = 14)
                }
                ProgressBar(
                    st.ratio, height = 8.dp, color = if (st.state == LimitState.EXCEEDED) p.alert else p.accent,
                    marker = Periods.elapsedDays(st.window, today)?.let { it.toFloat() / st.window.days },
                    planned = st.plannedRatio,
                )
                val daysLeft = (st.window.days - (Periods.elapsedDays(st.window, today) ?: 0)).coerceAtLeast(0)
                Text(
                    when {
                        st.state == LimitState.EXCEEDED -> stringResource(R.string.pace_over, money.format(-st.remaining, false), daysLeft)
                        daysLeft > 0 -> stringResource(R.string.pace_ok, money.format(st.remaining / daysLeft, false))
                        else -> stringResource(R.string.left_amount, money.format(st.remaining, false))
                    },
                    fontSize = 14.sp, color = if (st.state == LimitState.OK) p.muted else p.alert,
                )
                if (st.topup > 0) Muted(stringResource(R.string.limit_topup_included, money.format(st.topup, false)), size = 12)
                if (st.planned > 0) Muted(stringResource(R.string.home_planned, money.format(st.planned, false)), size = 12)
            }
        }
        GhostButton(stringResource(R.string.limits_add), icon = R.drawable.ph_plus, onClick = {
            editing = null to BudgetLimitData(budgetLineId = key, period = "month", amount = 0)
        })

        // Répartition du mois entre les personnes
        if (lookups.activePersons.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                lookups.activePersons.take(2).forEach { person ->
                    NCard(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val (bg, fg) = lookups.personColors(person.id, p)
                            Avatar(person.data.name, bg, fg, size = 18.dp)
                            Muted(person.data.name, size = 11)
                        }
                        AmountLabel(money.format(calc.consumption(month, key, person.id), false), size = 16, weight = FontWeight.Medium)
                    }
                }
            }
        }

        Column {
            Text(stringResource(R.string.line_this_month).uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted)
            if (monthOps.isEmpty()) Muted(stringResource(R.string.activity_empty), modifier = Modifier.padding(vertical = 8.dp))
            monthOps.forEach { OperationRow(it, lookups, onClick = { nav.edit(it.id) }, showDate = true) }
        }
    }

    editing?.let { (id, data) ->
        LimitDialog(data, lookups.activePersons.map { it.id to it.data.name }, onDismiss = { editing = null },
            onDelete = id?.let { { vm.deleteLimit(it); editing = null } },
            onSave = { vm.saveLimit(it, id); editing = null },
            onSpread = { vm.saveLimitAndSpread(it, id); editing = null })
    }
}

@Composable
fun periodName(period: PeriodType): String = stringResource(
    when (period) {
        PeriodType.WEEK -> R.string.period_weekly
        PeriodType.MONTH -> R.string.period_monthly
        PeriodType.QUARTER -> R.string.period_quarterly
        PeriodType.YEAR -> R.string.period_yearly
        PeriodType.CUSTOM -> R.string.period_custom
    },
)

@Composable
private fun LimitDialog(
    initial: BudgetLimitData,
    persons: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (BudgetLimitData) -> Unit,
    onSpread: (BudgetLimitData) -> Unit,
) {
    var period by remember { mutableStateOf(initial.period) }
    var amount by remember { mutableStateOf(if (initial.amount > 0) Money.format(initial.amount, "fr", showCents = initial.amount % 100 != 0L).replace(Regex("[^0-9,]"), "") else "") }
    var person by remember { mutableStateOf(initial.personId) }
    var starts by remember { mutableStateOf(initial.startsOn ?: LocalDate.now().toString()) }
    var ends by remember { mutableStateOf(initial.endsOn ?: LocalDate.now().plusMonths(1).toString()) }
    val cents = Money.parseOrNull(amount)
    val datesOk = period != "custom" || runCatching { !LocalDate.parse(ends).isBefore(LocalDate.parse(starts)) }.getOrDefault(false)
    fun result() = initial.copy(period = period, amount = cents ?: 0, personId = person,
        startsOn = if (period == "custom") starts else null, endsOn = if (period == "custom") ends else null)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.limit_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Segmented(
                    listOf("week" to stringResource(R.string.period_week), "month" to stringResource(R.string.period_month),
                        "quarter" to stringResource(R.string.period_quarter_short), "year" to stringResource(R.string.period_year),
                        "custom" to stringResource(R.string.period_custom_short)),
                    period, { period = it },
                )
                OutlinedTextField(amount, { amount = it }, singleLine = true, label = { Text(stringResource(R.string.limit_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (period == "custom") {
                    OutlinedTextField(starts, { starts = it }, singleLine = true, label = { Text(stringResource(R.string.limit_from)) })
                    OutlinedTextField(ends, { ends = it }, singleLine = true, label = { Text(stringResource(R.string.limit_to)) })
                }
                if (persons.size > 1) {
                    Muted(stringResource(R.string.limit_scope), size = 12)
                    Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.scope_household)) + persons, person, { person = it })
                }
                if (period != "custom") {
                    GhostButton(stringResource(R.string.limit_spread), onClick = { if (cents != null && cents >= 0) onSpread(result()) })
                    Muted(stringResource(R.string.limit_spread_hint), size = 12)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = cents != null && cents >= 0 && datesOk, onClick = {
                onSave(result())
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

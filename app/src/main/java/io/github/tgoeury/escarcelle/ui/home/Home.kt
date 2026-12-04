package io.github.tgoeury.escarcelle.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.LimitState
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.SettlementData
import io.github.tgoeury.escarcelle.data.prefs.Settings
import io.github.tgoeury.escarcelle.ui.BudgetCalc
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.Routes
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.Avatar
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.IconTile
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.OperationRow
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.ProgressBar
import io.github.tgoeury.escarcelle.ui.components.SectionTitle
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.recurring.UpcomingBills
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle

data class HomeUi(
    val calc: BudgetCalc? = null,
    val recent: List<Item<OperationData>> = emptyList(),
    val settlements: List<Item<SettlementData>> = emptyList(),
    val pending: Int = 0,
    val errors: Int = 0,
    val syncing: Boolean = false,
    val settings: Settings = Settings(),
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val status = combine(c.repository.pendingCount, c.repository.errorCount, c.syncing, c.prefs.settings) { a, b, s, st -> listOf(a, b, s, st) }
    private val limitsAndBills = combine(c.repository.limits, c.repository.recurring) { l, r -> l to r }
    val ui: StateFlow<HomeUi> = combine(
        lookupsFlow(c),
        c.repository.operations, // toutes : l'équilibre entre personnes porte sur tout l'historique
        limitsAndBills,
        c.repository.settlements,
        status,
    ) { lookups, ops, (limits, recurring), settlements, st ->
        HomeUi(
            calc = BudgetCalc(lookups, ops, limits, recurring = recurring),
            recent = ops.sortedWith(compareByDescending<Item<OperationData>> { it.data.date }.thenByDescending { it.updatedAt }).take(5),
            settlements = settlements,
            pending = st[0] as Int,
            errors = st[1] as Int,
            syncing = st[2] as Boolean,
            settings = st[3] as Settings,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUi())

    fun syncNow() = viewModelScope.launch { c.syncNow() }

    /** « Solder » : enregistre le remboursement qui remet les compteurs à zéro (A-10). */
    fun settle(from: String, to: String, amount: Long) = viewModelScope.launch {
        c.repository.save(Entity.SETTLEMENT, SettlementData(from, to, amount, LocalDate.now().toString()), SettlementData.serializer())
    }
}

@Composable
fun HomeScreen(nav: Navigator) {
    val vm = appViewModel { HomeViewModel(it) }
    val ui by vm.ui.collectAsState()
    val calc = ui.calc ?: return
    val lookups = calc.lookups
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    val today = LocalDate.now()
    val month = Periods.windowFor(PeriodType.MONTH, today)
    val daysLeft = (month.days - (Periods.elapsedDays(month, today) ?: 0) + 1).toInt()
    val locale = io.github.tgoeury.escarcelle.ui.components.currentLocale()

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        // En-tête
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Muted(stringResource(R.string.home_household_month, today.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)))
                Text(
                    stringResource(if (LocalTime.now().hour in 5..17) R.string.home_hello else R.string.home_evening, lookups.personName(lookups.me)),
                    style = MaterialTheme.typography.titleLarge, color = p.text,
                )
            }
            Row(Modifier.clickable { nav.go(Routes.SETTINGS) }) {
                lookups.activePersons.sortedBy { it.id != lookups.me }.forEachIndexed { i, person ->
                    val (bg, fg) = lookups.personColors(person.id, p)
                    Box(Modifier.offset(x = (-8 * i).dp)) { Avatar(person.data.name, bg, fg) }
                }
            }
        }
        SyncStatus(ui, onSync = vm::syncNow)

        // Reste à dépenser
        val envelope = calc.monthlyEnvelope()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (envelope != null) {
                val (spent, planned, limit) = envelope
                // Reste à dépenser et rythme quotidien tiennent compte des échéances à venir (ADR-044).
                val remaining = envelope.remaining
                Muted(stringResource(R.string.home_left_together))
                BigAmount(money.format(remaining))
                Text(
                    stringResource(R.string.home_per_day, money.format(remaining / daysLeft.coerceAtLeast(1), showCents = false), daysLeft),
                    color = p.muted, fontSize = 14.sp,
                )
                val tooMuch = spent + planned > limit
                ProgressBar(
                    if (limit > 0) spent.toFloat() / limit else 1f, Modifier.padding(top = 8.dp),
                    color = if (spent > limit) p.accentHigh else p.accent,
                    marker = (Periods.elapsedDays(month, today) ?: 0).toFloat() / month.days,
                    planned = if (limit > 0) planned.toFloat() / limit else 0f,
                    plannedColor = (if (tooMuch) p.accentHigh else p.accent).copy(alpha = 0.35f),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Muted(
                        stringResource(R.string.home_spent, money.format(spent, showCents = false)) +
                            if (planned > 0) " · " + stringResource(R.string.home_planned, money.format(planned, showCents = false)) else "",
                        size = 12,
                    )
                    Muted(stringResource(R.string.home_of, money.format(limit, showCents = false)), size = 12)
                }
            } else {
                Muted(stringResource(R.string.home_spent_month))
                BigAmount(money.format(calc.consumption(month)))
                GhostButton(stringResource(R.string.home_set_budgets), onClick = { nav.tab(Routes.BUDGETS) })
            }
        }

        // Part de chacun et équilibre
        if (lookups.activePersons.size >= 2) {
            val spentTotal = calc.consumption(month).coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    lookups.activePersons.take(2).forEach { person ->
                        val share = calc.shareOf(person.id, month)
                        NCard(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val (bg, _) = lookups.personColors(person.id, p)
                                Box(Modifier.padding(2.dp)) { Avatar("", if (person.id == lookups.me) p.accent else p.muted, bg, size = 8.dp) }
                                Muted(person.data.name, size = 11)
                            }
                            AmountLabel(money.format(share, showCents = false), size = 18, weight = FontWeight.Medium)
                            Muted(stringResource(R.string.home_share_of_spending, (share * 100 / spentTotal).toInt()), size = 12)
                        }
                    }
                }
                BalanceRow(calc, ui, vm)
            }
        }

        // Lignes à surveiller
        val watch = lookups.topLevel().mapNotNull { line ->
            calc.limitsOf(line.id).firstOrNull { it.period == PeriodType.MONTH }?.let { line to calc.status(it) }
        }.sortedByDescending { it.second.ratio }.take(3)
        if (watch.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle(stringResource(R.string.home_watch_list)) {
                    GhostButton(stringResource(R.string.home_all_budgets), onClick = { nav.tab(Routes.BUDGETS) })
                }
                watch.forEach { (line, status) ->
                    Row(Modifier.fillMaxWidth().clickable { nav.go(Routes.line(line.id)) }, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(line.data.icon)
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(line.data.name, fontSize = 14.sp, color = p.text)
                                val over = status.state == LimitState.EXCEEDED
                                Text(
                                    if (over) stringResource(R.string.over_by, money.format(-status.remaining, false))
                                    else stringResource(R.string.left_amount, money.format(status.remaining, false)),
                                    fontSize = 13.sp, color = if (status.state == LimitState.OK) p.muted else p.accentHigh,
                                )
                            }
                            ProgressBar(status.ratio, height = 4.dp, color = if (status.state == LimitState.EXCEEDED) p.accentHigh else p.accent,
                                planned = status.plannedRatio)
                        }
                    }
                }
            }
        }

        UpcomingBills(nav, lookups)

        // Dernières opérations
        Column {
            SectionTitle(stringResource(R.string.home_recent)) {
                GhostButton(stringResource(R.string.home_all_activity), onClick = { nav.tab(Routes.ACTIVITY) })
            }
            if (ui.recent.isEmpty()) Muted(stringResource(R.string.activity_empty), modifier = Modifier.padding(vertical = 12.dp))
            ui.recent.forEach { OperationRow(it, lookups, onClick = { nav.edit(it.id) }, showDate = true) }
        }
    }
}

@Composable
private fun BigAmount(text: String) {
    val p = LocalPalette.current
    val split = text.lastIndexOfAny(charArrayOf(',', '.'))
    Row(verticalAlignment = Alignment.Bottom) {
        if (split > 0 && text.length - split <= 6) {
            Text(text.substring(0, split), style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"), color = p.text)
            Text(text.substring(split), style = MaterialTheme.typography.headlineMedium, color = p.muted, modifier = Modifier.padding(bottom = 6.dp))
        } else {
            Text(text, style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"), color = p.text)
        }
    }
}

@Composable
private fun BalanceRow(calc: BudgetCalc, ui: HomeUi, vm: HomeViewModel) {
    val p = LocalPalette.current
    val lookups = calc.lookups
    val money = rememberMoney(lookups.household.currency)
    val me = lookups.me ?: return
    val partner = lookups.others().firstOrNull() ?: return
    val mine = calc.balances(ui.settlements)[me] ?: 0
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                Math.abs(mine) < 1 -> stringResource(R.string.balance_square)
                mine > 0 -> stringResource(R.string.balance_owes_you, partner.data.name, money.format(mine))
                else -> stringResource(R.string.balance_you_owe, partner.data.name, money.format(-mine))
            },
            color = p.muted, fontSize = 13.sp, modifier = Modifier.weight(1f),
        )
        if (Math.abs(mine) >= 1) {
            GhostButton(stringResource(R.string.balance_settle), onClick = {
                if (mine > 0) vm.settle(partner.id, me, mine) else vm.settle(me, partner.id, -mine)
            })
        }
    }
}

@Composable
private fun SyncStatus(ui: HomeUi, onSync: () -> Unit) {
    val p = LocalPalette.current
    val s = ui.settings
    val text = when {
        ui.syncing -> stringResource(R.string.sync_running)
        s.lastSyncError?.startsWith("api:") == true -> stringResource(R.string.sync_incompatible)
        s.lastReachable == false -> stringResource(R.string.sync_unreachable, ui.pending)
        ui.pending > 0 -> stringResource(R.string.sync_pending, ui.pending)
        s.lastSyncAt != null -> stringResource(R.string.sync_done_at, java.time.Instant.ofEpochMilli(s.lastSyncAt)
            .atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).toString().take(5))
        else -> stringResource(R.string.sync_never)
    }
    Row(Modifier.clickable(onClick = onSync).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PhIcon(
            if (s.lastReachable == false) R.drawable.ph_cloud_slash else if (ui.pending > 0) R.drawable.ph_cloud_arrow_up else R.drawable.ph_cloud_check,
            tint = p.faint, size = 14.dp,
        )
        Muted(text + if (ui.errors > 0) " · " + stringResource(R.string.sync_errors, ui.errors) else "", size = 12)
    }
}

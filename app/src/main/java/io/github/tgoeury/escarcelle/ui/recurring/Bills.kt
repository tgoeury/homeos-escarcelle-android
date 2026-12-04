package io.github.tgoeury.escarcelle.ui.recurring

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.core.PeriodType
import io.github.tgoeury.escarcelle.core.Periods
import io.github.tgoeury.escarcelle.core.Recurrences
import io.github.tgoeury.escarcelle.data.model.AllocationData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.RecurringData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.Routes
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.ChoiceChip
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.IconTile
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.SectionTitle
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.ToggleRow
import io.github.tgoeury.escarcelle.ui.components.dayLabel
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.editor.EditorPreset
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Échéance d'une facture : prochaine date à payer de la période en cours, et état. */
data class Due(val item: Item<RecurringData>, val date: LocalDate?, val paidOn: LocalDate?) {
    val paid: Boolean get() = paidOn != null
}

fun dues(recurring: List<Item<RecurringData>>, ops: List<Item<OperationData>>, today: LocalDate = LocalDate.now()): List<Due> =
    recurring.filter { it.data.active }.map { r ->
        val freq = Recurrences.Frequency.of(r.data.frequency)
        val anchor = LocalDate.parse(r.data.anchorDate)
        val end = r.data.endDate?.let(LocalDate::parse)
        val current = Recurrences.occurrences(anchor, freq, end, Recurrences.billingWindow(freq, today)).firstOrNull()
        val window = current?.let { Recurrences.billingWindow(freq, it) }
        val paid = window?.let { w ->
            ops.filter { it.data.recurringId == r.id }.map { LocalDate.parse(it.data.date) }.firstOrNull { w.contains(it) }
        }
        Due(r, current ?: Recurrences.next(anchor, freq, end, today), paid)
    }

class BillsViewModel(private val c: AppContainer) : ViewModel() {
    val lookups = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val dues: StateFlow<List<Due>> = combine(c.repository.recurring, c.repository.operations) { r, o -> dues(r, o) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(id: String?, data: RecurringData) = viewModelScope.launch { c.repository.save(Entity.RECURRING, data, RecurringData.serializer(), id) }
    fun delete(id: String) = viewModelScope.launch { c.repository.delete(Entity.RECURRING, id) }

    /** « Marquer payé » : crée l'opération liée à l'échéance (A-09). */
    fun markPaid(due: Due) = viewModelScope.launch {
        val r = due.item.data
        val line = r.budgetLineId ?: return@launch
        c.repository.saveOperation(
            OperationData(
                date = LocalDate.now().toString(), direction = "out", kind = "expense", amount = r.amount, origin = r.name,
                accountId = r.accountId, paidBy = r.paidBy ?: lookups.value.me, shared = r.shared, source = "recurring",
                recurringId = due.item.id, allocations = listOf(AllocationData(line, r.amount)),
            ),
        )
    }
}

@Composable
fun BillsScreen(nav: Navigator) {
    val vm = appViewModel { BillsViewModel(it) }
    val lookups by vm.lookups.collectAsState()
    val dues by vm.dues.collectAsState()
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    var editing by remember { mutableStateOf<Pair<String?, RecurringData>?>(null) }
    val month = Periods.windowFor(PeriodType.MONTH, LocalDate.now())

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        GhostButton(stringResource(R.string.action_back), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        Text(stringResource(R.string.bills_title), style = MaterialTheme.typography.headlineMedium, color = p.text)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NCard(Modifier.weight(1f)) {
                Muted(stringResource(R.string.bills_monthly), size = 11)
                AmountLabel(money.format(dues.sumOf { Recurrences.monthlyEquivalent(it.item.data.amount, Recurrences.Frequency.of(it.item.data.frequency)) }, false),
                    size = 20, weight = FontWeight.Medium)
            }
            NCard(Modifier.weight(1f)) {
                Muted(stringResource(R.string.bills_still_due), size = 11)
                AmountLabel(money.format(dues.filter { !it.paid && it.date != null && month.contains(it.date) }.sumOf { it.item.data.amount }),
                    size = 20, weight = FontWeight.Medium, color = p.accentHigh)
            }
        }
        for ((kind, title) in listOf("bill" to R.string.bills_bills, "subscription" to R.string.bills_subscriptions)) {
            val list = dues.filter { it.item.data.kind == kind }.sortedBy { it.date }
            if (list.isEmpty()) continue
            Column {
                Text(stringResource(title).uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted)
                list.forEach { due -> DueRow(due, lookups, onEdit = { editing = due.item.id to due.item.data }, onPay = {
                    if (due.item.data.budgetLineId != null) vm.markPaid(due)
                    else nav.add(EditorPreset(amount = due.item.data.amount, origin = due.item.data.name, source = "recurring",
                        recurringId = due.item.id))
                }) }
            }
        }
        if (dues.isEmpty()) Muted(stringResource(R.string.bills_empty))
        AccentButton(stringResource(R.string.bills_add), icon = R.drawable.ph_plus, modifier = Modifier.fillMaxWidth(), onClick = {
            editing = null to RecurringData(name = "", amount = 0, anchorDate = LocalDate.now().toString(), paidBy = lookups.me)
        })
    }
    editing?.let { (id, data) ->
        RecurringDialog(id, data, lookups, onDismiss = { editing = null }, onDelete = id?.let { { vm.delete(it); editing = null } }) {
            vm.save(id, it); editing = null
        }
    }
}

@Composable
private fun DueRow(due: Due, lookups: Lookups, onEdit: () -> Unit, onPay: () -> Unit) {
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    val r = due.item.data
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(r.icon ?: lookups.line(r.budgetLineId)?.data?.icon)
        Column(Modifier.weight(1f)) {
            Text(r.name, fontSize = 14.sp, color = p.text)
            val who = if (r.shared) stringResource(R.string.bills_split) else stringResource(R.string.bills_pays, lookups.personName(r.paidBy))
            val line = lookups.line(r.budgetLineId)?.data?.name ?: stringResource(R.string.bills_no_line_short)
            Muted(
                when {
                    due.paidOn != null -> stringResource(R.string.bills_paid_on, dayLabel(due.paidOn))
                    due.date != null -> stringResource(R.string.bills_due_on, dayLabel(due.date))
                    else -> stringResource(R.string.bills_ended)
                } + " · " + who + " · " + line,
                size = 12,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AmountLabel((if (r.estimated) "≈ " else "") + money.format(r.amount))
            if (due.paid) Muted(stringResource(R.string.bills_paid), size = 10)
            else if (due.date != null) GhostButton(stringResource(R.string.bills_mark_paid), onClick = onPay)
        }
    }
}

/** Les deux prochaines échéances non payées du mois, pour l'accueil. */
@Composable
fun UpcomingBills(nav: Navigator, lookups: Lookups) {
    val vm = appViewModel { BillsViewModel(it) }
    val dues by vm.dues.collectAsState()
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    val month = Periods.windowFor(PeriodType.MONTH, LocalDate.now())
    val upcoming = dues.filter { !it.paid && it.date != null && month.contains(it.date) }.sortedBy { it.date }.take(2)
    if (dues.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.home_upcoming_bills)) {
            GhostButton(stringResource(R.string.home_all_bills), onClick = { nav.go(Routes.BILLS) })
        }
        if (upcoming.isEmpty()) Muted(stringResource(R.string.bills_all_paid), size = 13)
        upcoming.forEach { due ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PhIcon(due.item.data.icon ?: lookups.line(due.item.data.budgetLineId)?.data?.icon, tint = p.muted, size = 18.dp, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(due.item.data.name, fontSize = 14.sp, color = p.text)
                    Muted(stringResource(R.string.bills_due_on, dayLabel(due.date!!)), size = 12)
                }
                AmountLabel(money.format(due.item.data.amount))
            }
        }
    }
}

@Composable
private fun RecurringDialog(
    id: String?,
    initial: RecurringData,
    lookups: Lookups,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (RecurringData) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var amount by remember { mutableStateOf(if (initial.amount > 0) (initial.amount / 100.0).toString().replace('.', ',').removeSuffix(",0") else "") }
    var kind by remember { mutableStateOf(initial.kind) }
    var frequency by remember { mutableStateOf(initial.frequency) }
    var anchor by remember { mutableStateOf(initial.anchorDate) }
    var line by remember { mutableStateOf(initial.budgetLineId) }
    var shared by remember { mutableStateOf(initial.shared) }
    var payer by remember { mutableStateOf(initial.paidBy) }
    var estimated by remember { mutableStateOf(initial.estimated) }
    var active by remember { mutableStateOf(initial.active) }
    val cents = Money.parseOrNull(amount)
    val dateOk = runCatching { LocalDate.parse(anchor) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (id == null) R.string.bills_add else R.string.bills_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(listOf("bill" to stringResource(R.string.bills_bill), "subscription" to stringResource(R.string.bills_subscription)), kind, { kind = it })
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.field_name)) })
                OutlinedTextField(amount, { amount = it }, singleLine = true, label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                // Ligne de budget (ADR-044) : l'échéance y compte « à venir » jusqu'à son paiement.
                Text(stringResource(R.string.field_line), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(stringResource(R.string.bills_no_line), line == null, { line = null })
                    lookups.ordered("expense").forEach { l ->
                        val parent = lookups.line(l.data.parentId)
                        ChoiceChip(if (parent != null) "${parent.data.name} › ${l.data.name}" else l.data.name, line == l.id, { line = l.id }, icon = l.data.icon)
                    }
                }
                Muted(stringResource(if (line == null) R.string.bills_no_line_help else R.string.bills_line_help), size = 12)
                ToggleRow(stringResource(R.string.bills_estimated), null, estimated) { estimated = it }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segmented(listOf("weekly" to stringResource(R.string.period_week), "monthly" to stringResource(R.string.period_month),
                        "quarterly" to stringResource(R.string.period_quarter_short), "yearly" to stringResource(R.string.period_year)), frequency, { frequency = it })
                }
                OutlinedTextField(anchor, { anchor = it }, singleLine = true, label = { Text(stringResource(R.string.bills_first_due)) })
                ToggleRow(stringResource(R.string.shared), null, shared) { shared = it }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segmented(lookups.activePersons.map { it.id to it.data.name }, payer ?: "", { payer = it })
                }
                if (id != null) ToggleRow(stringResource(R.string.bills_active), null, active) { active = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (cents ?: 0) > 0 && dateOk, onClick = {
                onSave(initial.copy(name = name.trim(), amount = cents!!, kind = kind, frequency = frequency, anchorDate = anchor,
                    budgetLineId = line, shared = shared, paidBy = payer, estimated = estimated, active = active))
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

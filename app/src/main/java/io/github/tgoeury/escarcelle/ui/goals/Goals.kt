package io.github.tgoeury.escarcelle.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.core.GoalProgress
import io.github.tgoeury.escarcelle.core.Goals
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.GoalData
import io.github.tgoeury.escarcelle.data.model.GoalEntryData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.Routes
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.ChoiceChip
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.ToggleRow
import io.github.tgoeury.escarcelle.ui.components.dayLabel
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val GOAL_ICONS = listOf("ph-airplane-tilt", "ph-lifebuoy", "ph-armchair", "ph-house", "ph-car", "ph-gift", "ph-heart", "ph-graduation-cap", "ph-piggy-bank", "ph-star", "ph-target")

/** Un objectif, ses versements, et les virements qui lui sont rattachés (ADR-032). */
data class GoalView(val goal: Item<GoalData>, val entries: List<Item<GoalEntryData>>, val transfers: List<Item<OperationData>>, val progress: GoalProgress)

fun goalViews(goals: List<Item<GoalData>>, entries: List<Item<GoalEntryData>>, ops: List<Item<OperationData>>, today: LocalDate = LocalDate.now()) =
    goals.map { g ->
        val e = entries.filter { it.data.goalId == g.id }
        val t = ops.filter { it.data.kind == "transfer" && it.data.transferRole == "goal" && it.data.goalId == g.id }
        GoalView(g, e, t, Goals.progress(g.data.target, g.data.deadline?.let(LocalDate::parse), e.map { it.data.amount } + t.map { it.data.amount }, today))
    }

class GoalsViewModel(private val c: AppContainer) : ViewModel() {
    val lookups = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val goals: StateFlow<List<GoalView>> = combine(c.repository.goals, c.repository.goalEntries, c.repository.operations) { g, e, o -> goalViews(g, e, o) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Crée ou modifie l'objectif ; à la création, « déjà épargné » devient le premier versement. */
    fun save(id: String?, data: GoalData, initialSaved: Long) = viewModelScope.launch {
        val goalId = c.repository.save(Entity.GOAL, data, GoalData.serializer(), id)
        if (id == null && initialSaved > 0) contribute(goalId, initialSaved, c.prefs.current().personId, note = null)
    }

    fun contribute(goalId: String, amount: Long, person: String?, note: String?) = viewModelScope.launch {
        c.repository.save(Entity.GOAL_ENTRY, GoalEntryData(goalId, LocalDate.now().toString(), amount, person ?: c.prefs.current().personId, note), GoalEntryData.serializer())
    }

    fun deleteEntry(id: String) = viewModelScope.launch { c.repository.delete(Entity.GOAL_ENTRY, id) }
    fun delete(id: String) = viewModelScope.launch { c.repository.delete(Entity.GOAL, id) }
}

@Composable
fun GoalsList(nav: Navigator) {
    val vm = appViewModel { GoalsViewModel(it) }
    val goals by vm.goals.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val money = rememberMoney(lookups.household.currency)
    var creating by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<GoalView?>(null) }
    val live = goals.filter { !it.goal.data.archived }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Muted(stringResource(R.string.goals_summary, money.format(live.sumOf { it.progress.saved }, false), live.size))
        live.forEach { view -> GoalCard(view, lookups, onOpen = { nav.go(Routes.goal(view.goal.id)) }, onAdd = { adding = view }) }
        AccentButton(stringResource(R.string.goals_new), icon = R.drawable.ph_plus, modifier = Modifier.fillMaxWidth(), onClick = { creating = true })
    }
    if (creating) GoalDialog(null, GoalData(name = "", target = 0, icon = "ph-piggy-bank"), lookups, onDismiss = { creating = false }) { data, saved ->
        vm.save(null, data, saved); creating = false
    }
    adding?.let { view -> ContributionDialog(view, lookups, onDismiss = { adding = null }) { amount, note -> vm.contribute(view.goal.id, amount, null, note); adding = null } }
}

@Composable
fun GoalCard(view: GoalView, lookups: Lookups, onOpen: () -> Unit, onAdd: () -> Unit) {
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    val g = view.goal.data
    val pr = view.progress
    val locale = io.github.tgoeury.escarcelle.ui.components.currentLocale()
    NCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(16.dp), onClick = onOpen) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(g.name, style = MaterialTheme.typography.titleMedium, color = p.text)
                Muted(
                    (g.personId?.let { lookups.personName(it) } ?: stringResource(R.string.shared)) +
                        (g.deadline?.let { " · " + stringResource(R.string.goals_target_date, LocalDate.parse(it).format(DateTimeFormatter.ofPattern("LLL yyyy", locale))) } ?: ""),
                    size = 11,
                )
            }
            PhIcon(g.icon, tint = p.accent, size = 22.dp)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AmountLabel(money.format(pr.saved, false), size = 24, weight = FontWeight.Medium)
            Muted(stringResource(R.string.home_of, money.format(pr.target, false)))
        }
        Ticks(pr.ratio)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    pr.reached -> stringResource(R.string.goals_reached)
                    pr.overdue -> stringResource(R.string.goals_overdue)
                    pr.monthlyPace != null -> stringResource(R.string.goals_pace, money.format(pr.monthlyPace, false))
                    else -> stringResource(R.string.goals_left, money.format(pr.remaining, false))
                },
                fontSize = 13.sp, color = if (pr.overdue) p.accentHigh else p.muted, modifier = Modifier.weight(1f),
            )
            if (!pr.reached) GhostButton(stringResource(R.string.goals_add_money), icon = R.drawable.ph_plus, onClick = onAdd)
        }
    }
}

/** Jauge en 20 crans, comme dans le design. */
@Composable
fun Ticks(ratio: Float) {
    val p = LocalPalette.current
    val filled = Math.round(ratio * 20)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(20) { i ->
            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(2.dp)).background(if (i < filled) p.accent else p.track))
        }
    }
}

@Composable
fun GoalDetailScreen(nav: Navigator, goalId: String) {
    val vm = appViewModel { GoalsViewModel(it) }
    val goals by vm.goals.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val view = goals.firstOrNull { it.goal.id == goalId } ?: return
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GhostButton(stringResource(R.string.goals_title), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
            GhostButton(stringResource(R.string.action_edit), icon = R.drawable.ph_pencil_simple, onClick = { editing = true })
        }
        GoalCard(view, lookups, onOpen = {}, onAdd = { adding = true })
        Text(stringResource(R.string.goals_history).uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted)
        val history = (view.entries.map { Triple(it.id, LocalDate.parse(it.data.date), it.data.amount to (it.data.note ?: lookups.personName(it.data.personId))) } +
            view.transfers.map { Triple("op:" + it.id, LocalDate.parse(it.data.date), it.data.amount to stringResource(R.string.goals_from_transfer)) })
            .sortedByDescending { it.second }
        if (history.isEmpty()) Muted(stringResource(R.string.goals_no_history))
        history.forEach { (id, day, pair) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(pair.second, fontSize = 14.sp, color = p.text)
                    Muted(dayLabel(day), size = 12)
                }
                AmountLabel((if (pair.first >= 0) "+" else "−") + money.format(Math.abs(pair.first)), color = if (pair.first >= 0) p.accentHigh else p.text)
                if (!id.startsWith("op:")) {
                    PhIcon(R.drawable.ph_x, tint = p.faint, size = 16.dp,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(4.dp)).clickable { vm.deleteEntry(id) })
                }
            }
        }
    }
    if (editing) GoalDialog(view.goal.id, view.goal.data, lookups, onDismiss = { editing = false },
        onDelete = { vm.delete(view.goal.id); editing = false; nav.back() }) { data, _ -> vm.save(view.goal.id, data, 0); editing = false }
    if (adding) ContributionDialog(view, lookups, onDismiss = { adding = false }) { amount, note -> vm.contribute(view.goal.id, amount, null, note); adding = false }
}

@Composable
private fun GoalDialog(id: String?, initial: GoalData, lookups: Lookups, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (GoalData, Long) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var target by remember { mutableStateOf(if (initial.target > 0) (initial.target / 100).toString() else "") }
    var deadline by remember { mutableStateOf(initial.deadline.orEmpty()) }
    var saved by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(initial.icon) }
    var person by remember { mutableStateOf(initial.personId) }
    var archived by remember { mutableStateOf(initial.archived) }
    val targetCents = Money.parseOrNull(target)
    val deadlineOk = deadline.isBlank() || runCatching { LocalDate.parse(deadline) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (id == null) R.string.goals_new else R.string.goals_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.field_name)) })
                OutlinedTextField(target, { target = it }, singleLine = true, label = { Text(stringResource(R.string.goals_target)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(deadline, { deadline = it }, singleLine = true, label = { Text(stringResource(R.string.goals_deadline)) },
                    placeholder = { Text("2027-06-21") })
                if (id == null) {
                    OutlinedTextField(saved, { saved = it }, singleLine = true, label = { Text(stringResource(R.string.goals_already_saved)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.shared)) + lookups.activePersons.map { it.id to it.data.name }, person, { person = it })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GOAL_ICONS.forEach { n -> ChoiceChip("", icon == n, { icon = n }, icon = n) }
                }
                if (id != null) ToggleRow(stringResource(R.string.field_archived), null, archived) { archived = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (targetCents ?: 0) > 0 && deadlineOk, onClick = {
                onSave(initial.copy(name = name.trim(), target = targetCents!!, deadline = deadline.ifBlank { null }, icon = icon, personId = person, archived = archived),
                    Money.parseOrNull(saved) ?: 0)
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

@Composable
private fun ContributionDialog(view: GoalView, lookups: Lookups, onDismiss: () -> Unit, onSave: (Long, String?) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var withdraw by remember { mutableStateOf(false) }
    val cents = Money.parseOrNull(amount)
    val money = rememberMoney(lookups.household.currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(view.goal.data.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(listOf(false to stringResource(R.string.goals_deposit), true to stringResource(R.string.goals_withdraw)), withdraw, { withdraw = it })
                OutlinedTextField(amount, { amount = it }, singleLine = true, label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2000L, 5000L, 10000L).forEach { v -> ChoiceChip(money.format(v, false), cents == v, { amount = (v / 100).toString() }) }
                }
                OutlinedTextField(note, { note = it }, singleLine = true, label = { Text(stringResource(R.string.editor_note)) })
            }
        },
        confirmButton = {
            TextButton(enabled = (cents ?: 0) > 0, onClick = { onSave(if (withdraw) -cents!! else cents!!, note.ifBlank { null }) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

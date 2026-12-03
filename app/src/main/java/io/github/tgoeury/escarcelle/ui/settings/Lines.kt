package io.github.tgoeury.escarcelle.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.model.AllocationData
import io.github.tgoeury.escarcelle.data.model.BudgetLimitData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.MerchantRuleData
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.data.model.RecurringData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.ChoiceChip
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.IconTile
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Icônes proposées pour une ligne de budget (toutes importées par tools/import_icons.py). */
val LINE_ICONS = listOf(
    "ph-house", "ph-lightning", "ph-drop", "ph-flame", "ph-wifi-high", "ph-basket", "ph-shopping-cart", "ph-fork-knife",
    "ph-car", "ph-gas-pump", "ph-train", "ph-first-aid-kit", "ph-stethoscope", "ph-paw-print", "ph-bone", "ph-ticket",
    "ph-bag", "ph-t-shirt", "ph-repeat", "ph-device-mobile", "ph-television", "ph-music-notes", "ph-wrench", "ph-gift",
    "ph-baby", "ph-graduation-cap", "ph-book", "ph-airplane-tilt", "ph-tree", "ph-heart", "ph-star", "ph-briefcase",
    "ph-coins", "ph-piggy-bank", "ph-bank", "ph-dots-three",
)

class LinesViewModel(private val c: AppContainer) : ViewModel() {
    val lookups = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val operations = c.repository.operations.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun save(id: String?, data: BudgetLineData) = viewModelScope.launch {
        c.repository.save(Entity.BUDGET_LINE, data, BudgetLineData.serializer(), id)
    }

    fun usage(lineId: String): Int = operations.value.count { op ->
        op.data.allocations.any { it.budgetLineId == lineId } || op.data.topupLineId == lineId
    }

    /** Suppression (ADR-030) : réaffecte opérations, limites, échéances et règles, puis supprime. */
    fun delete(lineId: String, reassignTo: String?) = viewModelScope.launch {
        val repo = c.repository
        if (reassignTo != null) {
            operations.value.filter { op -> op.data.allocations.any { it.budgetLineId == lineId } || op.data.topupLineId == lineId }
                .forEach { op -> repo.saveOperation(reassign(op, lineId, reassignTo), op.id) }
            repo.limits.first().filter { it.data.budgetLineId == lineId }
                .forEach { repo.save(Entity.BUDGET_LIMIT, it.data.copy(budgetLineId = reassignTo), BudgetLimitData.serializer(), it.id) }
            repo.recurring.first().filter { it.data.budgetLineId == lineId }
                .forEach { repo.save(Entity.RECURRING, it.data.copy(budgetLineId = reassignTo), RecurringData.serializer(), it.id) }
            repo.merchantRules.first().filter { it.data.budgetLineId == lineId }
                .forEach { repo.save(Entity.MERCHANT_RULE, it.data.copy(budgetLineId = reassignTo), MerchantRuleData.serializer(), it.id) }
        }
        repo.delete(Entity.BUDGET_LINE, lineId)
    }

    private fun reassign(op: Item<OperationData>, old: String, new: String): OperationData {
        val merged = linkedMapOf<String, Long>()
        op.data.allocations.forEach { a ->
            val key = if (a.budgetLineId == old) new else a.budgetLineId
            merged[key] = (merged[key] ?: 0) + a.amount
        }
        return op.data.copy(
            allocations = merged.map { (k, v) -> AllocationData(k, v) },
            topupLineId = if (op.data.topupLineId == old) new else op.data.topupLineId,
        )
    }
}

@Composable
fun LinesScreen(nav: Navigator) {
    val vm = appViewModel { LinesViewModel(it) }
    val lookups by vm.lookups.collectAsState()
    val p = LocalPalette.current
    var editing by remember { mutableStateOf<Pair<String?, BudgetLineData>?>(null) }
    var deleting by remember { mutableStateOf<Item<BudgetLineData>?>(null) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GhostButton(stringResource(R.string.settings_title), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        Text(stringResource(R.string.settings_lines), style = MaterialTheme.typography.headlineMedium, color = p.text)
        Muted(stringResource(R.string.lines_help), size = 13)
        for (kind in listOf("expense", "income")) {
            Section(stringResource(if (kind == "expense") R.string.lines_expenses else R.string.lines_incomes)) {
                lookups.ordered(kind).forEach { line ->
                    LineItem(line, child = line.data.parentId != null, onEdit = { editing = line.id to line.data }, onDelete = { deleting = line })
                }
                GhostButton(stringResource(R.string.lines_add), icon = R.drawable.ph_plus, onClick = {
                    editing = null to BudgetLineData(name = "", kind = kind, icon = "ph-dots-three", position = lookups.lines.size)
                })
            }
        }
        val archived = lookups.lines.filter { it.data.archived }
        if (archived.isNotEmpty()) {
            Section(stringResource(R.string.lines_archived)) {
                archived.forEach { line ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(line.data.name, Modifier.weight(1f), color = p.muted)
                        GhostButton(stringResource(R.string.lines_restore), onClick = { vm.save(line.id, line.data.copy(archived = false)) })
                    }
                }
            }
        }
    }

    editing?.let { (id, data) -> LineDialog(id, data, lookups, onDismiss = { editing = null }) { vm.save(id, it); editing = null } }
    deleting?.let { line -> DeleteLineDialog(line, lookups, vm.usage(line.id), vm, onDismiss = { deleting = null }) }
}

@Composable
private fun LineItem(line: Item<BudgetLineData>, child: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(start = if (child) 28.dp else 0.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(line.data.icon, size = if (child) 28.dp else 34.dp)
        Text(line.data.name, Modifier.weight(1f), color = p.text)
        PhIcon(R.drawable.ph_trash, tint = p.faint, size = 18.dp, modifier = Modifier.clickable(onClick = onDelete).padding(4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineDialog(id: String?, initial: BudgetLineData, lookups: Lookups, onDismiss: () -> Unit, onSave: (BudgetLineData) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var icon by remember { mutableStateOf(initial.icon) }
    var parent by remember { mutableStateOf(initial.parentId) }
    val hasChildren = id != null && lookups.children(id).isNotEmpty()
    // Un seul niveau (ADR-018) : parentes possibles = lignes de premier niveau du même type.
    val parents = lookups.topLevel(initial.kind).filter { it.id != id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (id == null) R.string.lines_add else R.string.lines_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.field_name)) })
                if (!hasChildren) {
                    Muted(stringResource(R.string.lines_parent), size = 12)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.lines_no_parent)) + parents.map { it.id to it.data.name }, parent, { parent = it })
                    }
                }
                Muted(stringResource(R.string.lines_icon), size = 12)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LINE_ICONS.forEach { name -> ChoiceChip("", icon == name, { icon = name }, icon = name) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(initial.copy(name = name.trim(), icon = icon, parentId = parent)) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun DeleteLineDialog(line: Item<BudgetLineData>, lookups: Lookups, usage: Int, vm: LinesViewModel, onDismiss: () -> Unit) {
    var target by remember { mutableStateOf<String?>(null) }
    val children = lookups.children(line.id)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lines_delete_title, line.data.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    children.isNotEmpty() -> Text(stringResource(R.string.lines_delete_children, children.size))
                    usage > 0 -> {
                        Text(stringResource(R.string.lines_delete_used, usage))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            lookups.ordered(line.data.kind).filter { it.id != line.id }.forEach { other ->
                                ChoiceChip(other.data.name, target == other.id, { target = other.id }, icon = other.data.icon)
                            }
                        }
                    }
                    else -> Text(stringResource(R.string.lines_delete_unused))
                }
            }
        },
        confirmButton = {
            Row {
                if (usage > 0 || children.isNotEmpty()) {
                    TextButton(onClick = { vm.save(line.id, line.data.copy(archived = true)); onDismiss() }) { Text(stringResource(R.string.lines_archive)) }
                }
                if (children.isEmpty()) {
                    TextButton(enabled = usage == 0 || target != null, onClick = { vm.delete(line.id, target); onDismiss() }) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

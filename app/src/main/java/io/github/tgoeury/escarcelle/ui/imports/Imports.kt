package io.github.tgoeury.escarcelle.ui.imports

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.remote.BatchResolution
import io.github.tgoeury.escarcelle.data.remote.BillCandidateDto
import io.github.tgoeury.escarcelle.data.remote.CandidateDto
import io.github.tgoeury.escarcelle.data.remote.ImportDto
import io.github.tgoeury.escarcelle.data.remote.LineResolution
import io.github.tgoeury.escarcelle.data.remote.Resolution
import io.github.tgoeury.escarcelle.data.remote.StatementLineDto
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.AmountLabel
import io.github.tgoeury.escarcelle.ui.components.ChoiceChip
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.dayLabel
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.shape
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Relevés (A-12) : l'analyse se fait sur le serveur, la revue demande donc d'être à la maison. */
class ImportsViewModel(private val c: AppContainer) : ViewModel() {
    val lookups = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val imports = MutableStateFlow<List<ImportDto>?>(null)
    val detail = MutableStateFlow<ImportDto?>(null)
    val offline = MutableStateFlow(false)
    val pending = MutableStateFlow(c.pendingStatements())
    val error = MutableStateFlow<String?>(null)

    fun refresh() = viewModelScope.launch {
        pending.value = c.pendingStatements()
        val api = c.currentApi() ?: return@launch
        runCatching { api.listImports() }.onSuccess { imports.value = it; offline.value = false }.onFailure { offline.value = true }
    }

    fun load(id: String) = viewModelScope.launch {
        val api = c.currentApi() ?: return@launch
        runCatching { api.getImport(id) }.onSuccess { detail.value = it; offline.value = false }.onFailure { offline.value = true }
    }

    fun queue(uri: Uri, name: String, account: String?) = viewModelScope.launch {
        runCatching { c.queueStatement(uri, name, account) }
        pending.value = c.pendingStatements()
        c.syncNow()
        refresh()
    }

    fun drop(p: AppContainer.PendingStatement) {
        c.dropPendingStatement(p)
        pending.value = c.pendingStatements()
    }

    fun resolve(importId: String, line: String, body: Resolution) = viewModelScope.launch {
        val api = c.currentApi() ?: return@launch
        runCatching { api.resolve(importId, line, body) }.onFailure { error.value = it.message }
        load(importId)
        c.syncNow() // l'opération créée arrive sur le téléphone
    }

    /** Enregistre d'un coup les lignes cochées ; renvoie les lignes refusées (restent cochées). */
    fun save(importId: String, choices: List<LineResolution>, onDone: (Set<String>) -> Unit) = viewModelScope.launch {
        val api = c.currentApi() ?: return@launch
        error.value = null
        runCatching { api.resolveMany(importId, BatchResolution(choices)) }
            .onSuccess { res ->
                detail.value = res
                error.value = res.refused.takeIf { it.isNotEmpty() }?.joinToString("\n") { r ->
                    (res.lines.firstOrNull { it.id == r.lineId }?.label ?: "?") + " : " + r.message
                }
                onDone(res.refused.mapNotNull { it.lineId }.toSet())
            }
            .onFailure { error.value = it.message; offline.value = it is java.io.IOException }
        c.syncNow() // les opérations créées ou fusionnées arrivent sur le téléphone
    }

    /** « Analyser à nouveau » : doublons, factures et lignes de budget des lignes à revoir. */
    fun rescan(importId: String, onDone: () -> Unit) = viewModelScope.launch {
        val api = c.currentApi() ?: return@launch
        error.value = null
        runCatching { api.rescan(importId) }
            .onSuccess { detail.value = it; onDone() }
            .onFailure { error.value = it.message; offline.value = it is java.io.IOException }
    }
}

/**
 * Action choisie pour une ligne à revoir : « confirm:<opération> », « bill:<facture> »,
 * « create », « personal », « ignored ». La ligne de budget sert à « create » et à une facture
 * hors budget.
 */
private data class Draft(val action: String, val budgetLineId: String?)

private fun defaultDraft(line: StatementLineDto): Draft = Draft(
    action = line.candidates.firstOrNull()?.let { "confirm:$it" }
        ?: line.billCandidates.firstOrNull()?.let { "bill:$it" }
        ?: "create",
    budgetLineId = line.suggestedLineId,
)

private fun Draft.toResolution(lineId: String): LineResolution {
    val (act, target) = action.split(":", limit = 2).let { it[0] to it.getOrNull(1) }
    return LineResolution(
        lineId,
        act,
        operationId = target.takeIf { act == "confirm" },
        recurringId = target.takeIf { act == "bill" },
        budgetLineId = budgetLineId.takeIf { act == "create" || act == "bill" },
    )
}

@Composable
fun ImportsScreen(nav: Navigator) {
    val vm = appViewModel { ImportsViewModel(it) }
    val imports by vm.imports.collectAsState()
    val pending by vm.pending.collectAsState()
    val offline by vm.offline.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val p = LocalPalette.current
    val context = LocalContext.current
    var picked by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    LaunchedEffect(Unit) { vm.refresh() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "releve"
            picked = uri to name
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GhostButton(stringResource(R.string.action_back), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        Text(stringResource(R.string.imports_title), style = MaterialTheme.typography.headlineMedium, color = p.text)
        Muted(stringResource(R.string.imports_help), size = 13)
        AccentButton(stringResource(R.string.imports_send), icon = R.drawable.ph_file_arrow_up, modifier = Modifier.fillMaxWidth(), onClick = {
            pick.launch(arrayOf("application/pdf", "text/csv", "text/comma-separated-values", "text/plain", "application/x-ofx", "application/octet-stream", "*/*"))
        })
        if (pending.isNotEmpty()) {
            Text(stringResource(R.string.imports_pending).uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted)
            pending.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, fontSize = 14.sp, color = p.text)
                        Muted(item.error?.let { stringResource(R.string.imports_refused, it) } ?: stringResource(R.string.imports_waiting), size = 12)
                    }
                    GhostButton(stringResource(R.string.action_delete), onClick = { vm.drop(item) })
                }
            }
        }
        if (offline) Muted(stringResource(R.string.imports_offline), size = 13)
        imports?.let { list ->
            if (list.isEmpty()) Muted(stringResource(R.string.activity_empty))
            list.forEach { imp ->
                NCard(Modifier.fillMaxWidth(), onClick = { nav.go("imports/${imp.id}") }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(imp.filename, color = p.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Muted(imp.format.uppercase(), size = 11)
                    }
                    Muted(
                        (lookups.account(imp.accountId)?.data?.name ?: stringResource(R.string.imports_no_account)) + " · " +
                            stringResource(R.string.imports_lines, imp.lineCount) +
                            if (imp.toReview > 0) " · " + stringResource(R.string.imports_to_review, imp.toReview) else " · ✓",
                        size = 12,
                    )
                }
            }
        }
    }
    picked?.let { (uri, name) ->
        var account by remember { mutableStateOf(lookups.settings.defaultAccountId) }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Muted(stringResource(R.string.imports_which_account), size = 13)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.imports_no_account)) +
                            lookups.accounts.filter { !it.data.archived }.map { it.id to it.data.name }, account, { account = it })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.queue(uri, name, account); picked = null }) { Text(stringResource(R.string.imports_send_short)) } },
            dismissButton = { TextButton(onClick = { picked = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
fun ImportDetailScreen(nav: Navigator, importId: String) {
    val vm = appViewModel(key = "import-$importId") { ImportsViewModel(it) }
    val imp by vm.detail.collectAsState()
    val offline by vm.offline.collectAsState()
    val error by vm.error.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    // Revue : chaque ligne garde son action choisie ; seules les lignes cochées sont enregistrées.
    val drafts = remember(importId) { mutableStateMapOf<String, Draft>() }
    val checked = remember(importId) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(importId) { vm.load(importId) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GhostButton(stringResource(R.string.imports_title), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
            if (offline) Muted(stringResource(R.string.imports_offline), size = 13)
            val d = imp ?: return@Column
            Text(d.filename, style = MaterialTheme.typography.headlineSmall, color = p.text)
            Muted(d.counts.entries.map { (k, v) -> "$v ${statusLabel(k)}" }.joinToString(" · "), size = 12)
            val open = d.lines.filter { it.status == "new" || it.status == "to_confirm" }
            if (open.isNotEmpty()) {
                GhostButton(stringResource(R.string.imports_rescan), icon = R.drawable.ph_arrow_clockwise, onClick = {
                    vm.rescan(d.id) { drafts.clear(); checked.clear() }
                })
                Muted(stringResource(R.string.imports_review_help), size = 12)
                val all = open.all { checked[it.id] == true }
                GhostButton(
                    stringResource(if (all) R.string.imports_select_none else R.string.imports_select_all),
                    icon = R.drawable.ph_check,
                    onClick = { open.forEach { checked[it.id] = !all } },
                )
            }
            error?.let { Text(stringResource(R.string.imports_refused_lines, it), color = p.accentHigh, fontSize = 13.sp) }
            d.lines.forEach { line ->
                LineCard(
                    d, line, lookups, vm, money,
                    draft = drafts[line.id] ?: defaultDraft(line),
                    checked = checked[line.id] == true,
                    onDraft = { drafts[line.id] = it; checked[line.id] = true },
                    onCheck = { checked[line.id] = it },
                )
            }
        }
        val d = imp
        val selected = d?.lines.orEmpty().filter { (it.status == "new" || it.status == "to_confirm") && checked[it.id] == true }
        if (d != null && d.lines.any { it.status == "new" || it.status == "to_confirm" }) {
            AccentButton(
                stringResource(R.string.imports_save_selected, selected.size),
                icon = R.drawable.ph_check,
                enabled = selected.isNotEmpty(),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.bg)
                    .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                onClick = {
                    val choices = selected.map { (drafts[it.id] ?: defaultDraft(it)).toResolution(it.id) }
                    vm.save(d.id, choices) { refused ->
                        checked.keys.retainAll(refused)
                        drafts.keys.retainAll(refused)
                    }
                },
            )
        }
    }
}

@Composable
private fun statusLabel(status: String): String = stringResource(
    when (status) {
        "matched" -> R.string.status_matched
        "to_confirm" -> R.string.status_to_confirm
        "new" -> R.string.status_new
        "created" -> R.string.status_created
        "personal" -> R.string.status_personal
        else -> R.string.status_ignored
    },
)

@Composable
private fun LineCard(
    d: ImportDto,
    line: StatementLineDto,
    lookups: Lookups,
    vm: ImportsViewModel,
    money: io.github.tgoeury.escarcelle.ui.components.MoneyFormat,
    draft: Draft,
    checked: Boolean,
    onDraft: (Draft) -> Unit,
    onCheck: (Boolean) -> Unit,
) {
    val p = LocalPalette.current
    val open = line.status == "new" || line.status == "to_confirm"
    NCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (open) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onCheck,
                    colors = CheckboxDefaults.colors(checkedColor = p.accent, uncheckedColor = p.muted, checkmarkColor = p.bg),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(line.label, fontSize = 13.sp, color = p.text)
                Muted(dayLabel(LocalDate.parse(line.date)) + " · " + statusLabel(line.status), size = 11)
            }
            AmountLabel(money.signed(line.amount, line.amount > 0), color = if (line.amount > 0) p.accentHigh else p.text)
        }
        if (!open) {
            GhostButton(stringResource(R.string.imports_undo), onClick = { vm.resolve(d.id, line.id, Resolution("new")) })
            return@NCard
        }
        // Confirmer fusionne : la saisie garde sa ligne, prend le montant du relevé (ADR-052).
        val details = line.candidateDetails.ifEmpty { line.candidates.map { CandidateDto(it) } }
        details.forEach { c ->
            val parts = listOfNotNull(
                c.date?.let { dayLabel(LocalDate.parse(it)) },
                if (c.amount != 0L && c.amount != Math.abs(line.amount)) {
                    money.format(c.amount) + " → " + money.format(Math.abs(line.amount))
                } else null,
                lookups.line(c.budgetLineId)?.data?.name,
            )
            ActionOption(stringResource(R.string.imports_merge, c.origin ?: "?", parts.joinToString(" · ")), draft.action == "confirm:${c.id}") {
                onDraft(draft.copy(action = "confirm:${c.id}"))
            }
        }
        // Fusionner avec une facture crée son paiement pour la période, sur sa ligne de budget.
        val bills = line.billDetails.ifEmpty { line.billCandidates.map { BillCandidateDto(it, "?") } }
        bills.forEach { b ->
            val parts = listOfNotNull(
                money.format(b.amount) + if (b.estimated) " (" + stringResource(R.string.imports_estimated) + ")" else "",
                b.due?.let { stringResource(R.string.imports_due_on, dayLabel(LocalDate.parse(it))) },
                lookups.line(b.budgetLineId)?.data?.name,
            )
            ActionOption(stringResource(R.string.imports_merge_bill, b.name, parts.joinToString(" · ")), draft.action == "bill:${b.id}") {
                onDraft(draft.copy(action = "bill:${b.id}"))
            }
        }
        ActionOption(stringResource(R.string.imports_create_entry), draft.action == "create") { onDraft(draft.copy(action = "create")) }
        val offBudgetBill = bills.any { draft.action == "bill:${it.id}" && it.budgetLineId == null }
        if (draft.action == "create" || offBudgetBill) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (lookups.ordered("expense") + if (line.amount > 0) lookups.ordered("income") else emptyList()).forEach { l ->
                    ChoiceChip(l.data.name, draft.budgetLineId == l.id, { onDraft(draft.copy(budgetLineId = l.id)) }, icon = l.data.icon)
                }
            }
        }
        ActionOption(stringResource(R.string.status_personal), draft.action == "personal") { onDraft(draft.copy(action = "personal")) }
        ActionOption(stringResource(R.string.imports_ignore), draft.action == "ignored") { onDraft(draft.copy(action = "ignored")) }
    }
}

/** Une action possible pour la ligne (bouton radio) : la choisir coche la ligne. */
@Composable
private fun ActionOption(text: String, selected: Boolean, onSelect: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(p.shape(8.dp)).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = p.accent, unselectedColor = p.muted), modifier = Modifier.padding(12.dp))
        Text(text, fontSize = 13.sp, color = if (selected) p.text else p.muted)
    }
}

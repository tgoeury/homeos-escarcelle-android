package io.github.tgoeury.escarcelle.ui.imports

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.remote.CandidateDto
import io.github.tgoeury.escarcelle.data.remote.ImportDto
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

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

    fun createAll(importId: String) = viewModelScope.launch {
        val api = c.currentApi() ?: return@launch
        runCatching { api.createAll(importId) }.onSuccess { detail.value = it }.onFailure { error.value = it.message }
        c.syncNow()
    }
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
    val lookups by vm.lookups.collectAsState()
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    LaunchedEffect(importId) { vm.load(importId) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GhostButton(stringResource(R.string.imports_title), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        if (offline) Muted(stringResource(R.string.imports_offline), size = 13)
        val d = imp ?: return@Column
        Text(d.filename, style = MaterialTheme.typography.headlineSmall, color = p.text)
        Muted(d.counts.entries.map { (k, v) -> "$v ${statusLabel(k)}" }.joinToString(" · "), size = 12)
        if ((d.counts["new"] ?: 0) > 0) {
            AccentButton(stringResource(R.string.imports_create_all), icon = R.drawable.ph_check, modifier = Modifier.fillMaxWidth(), onClick = { vm.createAll(d.id) })
        }
        d.lines.forEach { line -> LineCard(d, line, lookups, vm, money) }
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
private fun LineCard(d: ImportDto, line: StatementLineDto, lookups: Lookups, vm: ImportsViewModel, money: io.github.tgoeury.escarcelle.ui.components.MoneyFormat) {
    val p = LocalPalette.current
    var chosen by remember(line.id) { mutableStateOf(line.suggestedLineId) }
    NCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(line.label, fontSize = 13.sp, color = p.text)
                Muted(dayLabel(LocalDate.parse(line.date)) + " · " + statusLabel(line.status), size = 11)
            }
            AmountLabel(money.signed(line.amount, line.amount > 0), color = if (line.amount > 0) p.accentHigh else p.text)
        }
        when (line.status) {
            "matched", "created", "personal", "ignored" ->
                GhostButton(stringResource(R.string.imports_undo), onClick = { vm.resolve(d.id, line.id, Resolution("new")) })
            else -> {
                if (line.status == "to_confirm") {
                    // Confirmer fusionne : la saisie garde sa ligne, prend le montant du relevé (ADR-052).
                    val details = line.candidateDetails.ifEmpty { line.candidates.map { CandidateDto(it) } }
                    details.forEachIndexed { i, c ->
                        val parts = listOfNotNull(
                            c.date?.let { dayLabel(LocalDate.parse(it)) },
                            if (c.amount != 0L && c.amount != Math.abs(line.amount)) {
                                money.format(c.amount) + " → " + money.format(Math.abs(line.amount))
                            } else null,
                            lookups.line(c.budgetLineId)?.data?.name,
                        )
                        val text = stringResource(R.string.imports_merge, c.origin ?: "?", parts.joinToString(" · "))
                        val merge: () -> Unit = { vm.resolve(d.id, line.id, Resolution("confirm", operationId = c.id)) }
                        if (i == 0) {
                            AccentButton(text, onClick = merge, modifier = Modifier.fillMaxWidth(), icon = R.drawable.ph_check)
                        } else {
                            GhostButton(text, icon = R.drawable.ph_check, onClick = merge)
                        }
                    }
                    Muted(stringResource(R.string.imports_not_duplicate), size = 11)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (lookups.ordered("expense") + if (line.amount > 0) lookups.ordered("income") else emptyList()).forEach { l ->
                        ChoiceChip(l.data.name, chosen == l.id, { chosen = l.id }, icon = l.data.icon)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    GhostButton(stringResource(R.string.imports_create), icon = R.drawable.ph_plus, onClick = {
                        vm.resolve(d.id, line.id, Resolution("create", budgetLineId = chosen))
                    })
                    GhostButton(stringResource(R.string.status_personal), onClick = { vm.resolve(d.id, line.id, Resolution("personal")) })
                    GhostButton(stringResource(R.string.imports_ignore), onClick = { vm.resolve(d.id, line.id, Resolution("ignored")) })
                }
            }
        }
    }
}

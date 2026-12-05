package io.github.tgoeury.escarcelle.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.R
import kotlinx.coroutines.launch
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.ChoiceChip
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.rememberDayFormat
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.theme.HomeosTokens
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.shape
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Préremplissage venu d'ailleurs (OCR d'un ticket, échéance…). */
data class EditorPreset(
    val amount: Long? = null,
    val date: LocalDate? = null,
    val origin: String? = null,
    val lineId: String? = null,
    val source: String? = null,
    val type: EntryType? = null,
    val recurringId: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorSheet(operationId: String?, preset: EditorPreset? = null, onDismiss: () -> Unit, onSaved: (String) -> Unit = {}) {
    val vm = appViewModel(key = "editor-${operationId ?: "new"}-${preset.hashCode()}") { EditorViewModel(it, operationId) }
    val state by vm.state.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    remember(state.loaded, preset) {
        if (state.loaded && preset != null && state.id == null) {
            vm.update { s ->
                s.copy(
                    amountText = preset.amount?.let(EditorViewModel::centsToKeypad) ?: s.amountText,
                    date = preset.date ?: s.date,
                    origin = preset.origin ?: s.origin,
                    lineId = preset.lineId ?: s.lineId,
                    source = preset.source ?: s.source,
                    type = preset.type ?: s.type,
                    recurringId = preset.recurringId ?: s.recurringId,
                )
            }
            preset.origin?.let(vm::onOrigin)
        }
        0
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = p.surface,
        shape = if (p.hud) CutCornerShape(topEnd = HomeosTokens.CUT_LG) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Segmented(
                    listOf(EntryType.OUT to stringResource(R.string.type_out), EntryType.IN to stringResource(R.string.type_in),
                        EntryType.TRANSFER to stringResource(R.string.type_transfer)),
                    state.type, { t -> vm.update { it.copy(type = t, lineId = null, split = emptyList()) } },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScanButtons(vm)
                    if (state.id != null) {
                        GhostButton("", icon = R.drawable.ph_trash, onClick = { vm.delete(onDismiss) })
                    }
                }
            }
            AttachmentRow(vm, state)
            AmountDisplay(state.amountText, money.format(0).filter { !it.isDigit() && it != ',' && it != '.' }.trim())
            OutlinedTextField(
                state.origin, vm::onOrigin, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(stringResource(if (state.type == EntryType.OUT) R.string.editor_origin_out else R.string.editor_origin_in))
                },
            )
            when (state.type) {
                EntryType.OUT -> LineChips(lookups, "expense", state.lineId) { id -> vm.update { it.copy(lineId = id) } }
                EntryType.IN -> {
                    Segmented(listOf(InKind.REFUND to stringResource(R.string.in_refund), InKind.INCOME to stringResource(R.string.in_income)),
                        state.inKind, { k -> vm.update { it.copy(inKind = k, lineId = null) } })
                    Muted(stringResource(if (state.inKind == InKind.REFUND) R.string.in_refund_help else R.string.in_income_help), size = 12)
                    LineChips(lookups, if (state.inKind == InKind.REFUND) "expense" else "income", state.lineId) { id ->
                        vm.update { it.copy(lineId = if (it.lineId == id && it.inKind == InKind.INCOME) null else id) }
                    }
                }
                EntryType.TRANSFER -> TransferFields(vm, state, lookups)
            }
            if (state.needsLine) SplitEditor(vm, state, lookups)
            MetaRow(vm, state, lookups)
            Keypad(vm::press)
            val label = when (state.type) {
                EntryType.OUT -> R.string.editor_save_out
                EntryType.IN -> R.string.editor_save_in
                EntryType.TRANSFER -> R.string.editor_save_transfer
            }
            AccentButton(
                stringResource(label) + if (state.amount > 0) " · " + money.format(state.amount) else "",
                enabled = state.valid(), modifier = Modifier.fillMaxWidth(),
                onClick = { vm.save { onSaved(state.id ?: ""); onDismiss() } },
            )
        }
    }
}

/** Appareil photo du système (aucune permission caméra) ou fichier image / PDF (A-04). */
@Composable
private fun ScanButtons(vm: EditorViewModel) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val container = io.github.tgoeury.escarcelle.ui.appContainer()
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val takePicture = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture(),
    ) { ok -> if (ok) captureUri?.let { vm.scan(it) } }
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.scan(it, it.lastPathSegment) } }
    PhIcon(R.drawable.ph_camera, tint = p.accent, size = 22.dp, description = stringResource(R.string.scan_photo),
        modifier = Modifier.clip(p.shape(8.dp)).clickable {
            val file = container.scanner.captureFile()
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            captureUri = uri
            runCatching { takePicture.launch(uri) }
        }.padding(8.dp))
    PhIcon(R.drawable.ph_receipt, tint = p.accent, size = 22.dp, description = stringResource(R.string.scan_file),
        modifier = Modifier.clip(p.shape(8.dp)).clickable { pickFile.launch(arrayOf("image/*", "application/pdf")) }.padding(8.dp))
}

@Composable
private fun AttachmentRow(vm: EditorViewModel, state: EditorState) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val saved by vm.attachments.collectAsState()
    fun open(file: java.io.File, mime: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(intent) }
    }
    when {
        state.scanning -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent)
            Muted(stringResource(R.string.scan_reading), size = 12)
        }
        state.scanFailed -> Muted(stringResource(R.string.scan_failed), size = 12)
        state.attachment != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(stringResource(R.string.scan_attached), true, { open(java.io.File(state.attachment.path), state.attachment.mime) }, icon = "ph-paperclip")
            GhostButton(stringResource(R.string.scan_remove), onClick = vm::dropAttachment)
            Muted(stringResource(R.string.scan_check), size = 12)
        }
    }
    if (saved.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            saved.forEach { a ->
                ChoiceChip(a.data.originalName ?: stringResource(R.string.scan_receipt), false, {
                    scope.launch { vm.fetchAttachment(a.id, a.data.mime)?.let { open(it, a.data.mime) } }
                }, icon = "ph-paperclip")
            }
        }
    }
}

@Composable
private fun AmountDisplay(text: String, symbol: String) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
        Text(symbol, color = p.muted, fontSize = 28.sp, modifier = Modifier.padding(end = 4.dp, bottom = 6.dp))
        Text(
            text.ifEmpty { "0" }.replace('.', ','),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 52.sp, fontFeatureSettings = "tnum"),
            color = if (text.isEmpty()) p.faint else p.text,
        )
        Box(Modifier.padding(start = 3.dp, bottom = 10.dp).width(2.dp).height(40.dp).background(p.accent))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineChips(lookups: Lookups, kind: String, selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        lookups.ordered(kind).forEach { line ->
            val parent = lookups.line(line.data.parentId)
            val label = if (parent != null) "${parent.data.name} › ${line.data.name}" else line.data.name
            ChoiceChip(label, line.id == selected, { onPick(line.id) }, icon = line.data.icon)
        }
    }
}

@Composable
private fun TransferFields(vm: EditorViewModel, s: EditorState, lookups: Lookups) {
    val goals by vm.goals.collectAsState()
    Segmented(listOf(true to stringResource(R.string.transfer_in), false to stringResource(R.string.transfer_out)), s.transferIn,
        { v -> vm.update { it.copy(transferIn = v, transferRole = "neutral") } })
    val roles = if (s.transferIn) {
        listOf("topup" to R.string.role_topup, "income" to R.string.role_income, "neutral" to R.string.role_neutral)
    } else {
        listOf("neutral" to R.string.role_neutral, "goal" to R.string.role_goal)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        roles.forEach { (role, label) -> ChoiceChip(stringResource(label), s.transferRole == role, { vm.update { it.copy(transferRole = role) } }) }
    }
    when (s.transferRole) {
        "topup" -> {
            Muted(stringResource(R.string.role_topup_help), size = 12)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceChip(stringResource(R.string.limit_global), s.topupLineId == null, { vm.update { it.copy(topupLineId = null) } })
                lookups.topLevel().forEach { line ->
                    ChoiceChip(line.data.name, s.topupLineId == line.id, { vm.update { it.copy(topupLineId = line.id) } }, icon = line.data.icon)
                }
            }
            Segmented(
                listOf("week" to stringResource(R.string.period_week), "month" to stringResource(R.string.period_month),
                    "quarter" to stringResource(R.string.period_quarter), "year" to stringResource(R.string.period_year)),
                s.topupPeriod, { v -> vm.update { it.copy(topupPeriod = v) } },
            )
        }
        "goal" -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            goals.filter { !it.data.archived }.forEach { goal ->
                ChoiceChip(goal.data.name, s.goalId == goal.id, { vm.update { it.copy(goalId = goal.id) } }, icon = goal.data.icon)
            }
            if (goals.isEmpty()) Muted(stringResource(R.string.goals_none), size = 12)
        }
    }
    if (lookups.accounts.size > 1) {
        Muted(stringResource(if (s.transferIn) R.string.transfer_from else R.string.transfer_to), size = 12)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceChip(stringResource(R.string.account_external), s.counterpartAccountId == null, { vm.update { it.copy(counterpartAccountId = null) } })
            lookups.accounts.filter { !it.data.archived && it.id != s.accountId }.forEach { account ->
                ChoiceChip(account.data.name, s.counterpartAccountId == account.id, { vm.update { it.copy(counterpartAccountId = account.id) } })
            }
        }
    }
}

@Composable
private fun SplitEditor(vm: EditorViewModel, s: EditorState, lookups: Lookups) {
    val p = LocalPalette.current
    val money = rememberMoney(lookups.household.currency)
    if (s.split.isEmpty()) {
        GhostButton(stringResource(R.string.editor_split), icon = R.drawable.ph_arrows_left_right, onClick = {
            vm.update { it.copy(split = listOf(SplitRow(it.lineId, EditorViewModel.centsToKeypad(it.amount).replace('.', ',')), SplitRow(null, ""))) }
        })
        return
    }
    val kind = if (s.type == EntryType.IN && s.inKind == InKind.INCOME) "income" else "expense"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.split.forEachIndexed { index, row ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    lookups.line(row.lineId)?.data?.name ?: stringResource(R.string.editor_pick_line),
                    modifier = Modifier.weight(1f), color = if (row.lineId != null) p.text else p.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    row.amountText, { v -> vm.update { it.copy(split = it.split.toMutableList().also { l -> l[index] = row.copy(amountText = v) }) } },
                    singleLine = true, modifier = Modifier.width(110.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                PhIcon(R.drawable.ph_x, tint = p.muted, size = 18.dp, modifier = Modifier.clickable {
                    vm.update { st -> st.copy(split = st.split.filterIndexed { i, _ -> i != index }.let { if (it.size < 2) emptyList() else it }) }
                })
            }
            LineChipsCompact(lookups, kind, row.lineId) { id ->
                vm.update { st -> st.copy(split = st.split.toMutableList().also { l -> l[index] = row.copy(lineId = id) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GhostButton(stringResource(R.string.editor_split_add), icon = R.drawable.ph_plus, onClick = {
                vm.update { it.copy(split = it.split + SplitRow(null, "")) }
            })
            val diff = s.amount - s.splitTotal
            Muted(if (diff == 0L) "✓" else stringResource(R.string.editor_split_left, money.format(diff)), size = 12)
        }
    }
}

@Composable
private fun LineChipsCompact(lookups: Lookups, kind: String, selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lookups.ordered(kind).forEach { line -> ChoiceChip(line.data.name, line.id == selected, { onPick(line.id) }) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MetaRow(vm: EditorViewModel, s: EditorState, lookups: Lookups) {
    val dayFormat = rememberDayFormat()
    var pickDate by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ChoiceChip(
            if (s.date == LocalDate.now()) stringResource(R.string.today) else dayFormat(s.date), false, { pickDate = true },
            icon = "ph-calendar-blank",
        )
        lookups.activePersons.forEach { person ->
            ChoiceChip(person.data.name, s.paidBy == person.id, { vm.update { it.copy(paidBy = person.id) } }, icon = "ph-user")
        }
        if (s.type != EntryType.TRANSFER) {
            ChoiceChip(stringResource(R.string.shared), s.shared, { vm.update { it.copy(shared = true) } }, icon = "ph-users")
            ChoiceChip(stringResource(R.string.personal), !s.shared, { vm.update { it.copy(shared = false, myShare = null) } })
        }
        val jointMode = lookups.household.jointAccountMode
        lookups.accounts.filter { !it.data.archived }.forEach { account ->
            ChoiceChip(account.data.name, s.accountId == account.id, {
                vm.update {
                    val picked = if (it.accountId == account.id) null else account.id
                    // Compte joint (ADR-045) : dépense commune par nature.
                    val joint = jointMode && picked != null && account.data.ownerId == null
                    it.copy(accountId = picked, shared = if (joint && it.type != EntryType.TRANSFER) true else it.shared)
                }
            }, icon = "ph-bank")
        }
    }
    if (lookups.household.jointAccountMode && s.type != EntryType.TRANSFER && s.accountId != null &&
        lookups.account(s.accountId)?.data?.ownerId == null && lookups.account(s.accountId) != null
    ) {
        Muted(stringResource(R.string.editor_joint_hint), size = 12)
    }
    if (s.shared && s.type != EntryType.TRANSFER && lookups.others().isNotEmpty() && lookups.me != null) {
        val partner = lookups.others().first()
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Muted(
                    if (s.myShare == null) stringResource(R.string.editor_share_default)
                    else "${lookups.personName(lookups.me)} ${s.myShare} % · ${partner.data.name} ${100 - s.myShare} %",
                    size = 12,
                )
                GhostButton(stringResource(if (s.myShare == null) R.string.editor_share_custom else R.string.editor_share_reset), onClick = {
                    vm.update { it.copy(myShare = if (it.myShare == null) 50 else null) }
                })
            }
            if (s.myShare != null) Slider(s.myShare.toFloat(), { v -> vm.update { it.copy(myShare = Math.round(v)) } }, valueRange = 0f..100f, steps = 19)
        }
    }
    OutlinedTextField(s.note, { v -> vm.update { it.copy(note = v) } }, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.editor_note)) }, singleLine = true)
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = s.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> vm.update { it.copy(date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) } }
                    pickDate = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun Keypad(onKey: (Char) -> Unit) {
    val p = LocalPalette.current
    val keys = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', ',', '0', '⌫')
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { key ->
                    Box(
                        Modifier.weight(1f).height(46.dp).clip(p.shape(8.dp)).clickable { onKey(key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == '⌫') PhIcon(R.drawable.ph_backspace, tint = p.text, size = 22.dp)
                        else Text(key.toString(), fontSize = 22.sp, color = p.text)
                    }
                }
            }
        }
    }
}

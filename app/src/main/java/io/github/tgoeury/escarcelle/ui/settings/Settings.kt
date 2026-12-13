package io.github.tgoeury.escarcelle.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.ui.accountBalanceAt
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.BuildConfigInfo
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.model.AccountData
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.data.prefs.ThemeMode
import io.github.tgoeury.escarcelle.data.remote.AppUpdateInfo
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.Routes
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.Avatar
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.ProgressBar
import io.github.tgoeury.escarcelle.ui.components.SecondaryButton
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.ToggleRow
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.update.UpdateError
import io.github.tgoeury.escarcelle.update.UpdateState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val lookups = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val sync = combine(c.repository.pendingCount, c.repository.errorCount, c.syncing) { a, b, s -> Triple(a, b, s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Triple(0, 0, false))

    fun savePerson(id: String?, data: PersonData) = viewModelScope.launch { c.repository.save(Entity.PERSON, data, PersonData.serializer(), id) }
    /** Toutes les opérations : le solde d'un compte part de son dernier recalage. */
    val operations = c.repository.operations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun saveAccount(id: String?, data: AccountData) = viewModelScope.launch { c.repository.save(Entity.ACCOUNT, data, AccountData.serializer(), id) }
    fun setDefaultAccount(id: String?) = viewModelScope.launch { c.prefs.setDefaultAccount(id) }
    fun setSplit(weights: Map<String, Int>) = viewModelScope.launch {
        c.repository.saveHousehold(c.repository.householdNow().copy(defaultSplit = weights))
    }
    fun setJointMode(on: Boolean) = viewModelScope.launch {
        c.repository.saveHousehold(c.repository.householdNow().copy(jointAccountMode = on))
    }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { c.prefs.setTheme(mode) }
    fun setNotifications(budget: Boolean? = null, goals: Boolean? = null, weekly: Boolean? = null) =
        viewModelScope.launch { c.prefs.setNotifications(budget, goals, weekly) }
    fun syncNow() = viewModelScope.launch { c.syncNow() }

    // Mise à jour de l'appli (ADR-047) : dans la portée de l'appli, pour survivre à la sortie de l'écran.
    val update = c.updater.state
    fun checkUpdate() = c.scope.launch { c.updater.check() }
    fun installUpdate(info: AppUpdateInfo) = c.scope.launch { c.updater.downloadAndInstall(info) }
    fun canInstall() = c.updater.canInstall()
    fun unknownSourcesIntent() = c.updater.unknownSourcesIntent()
    fun switchPerson() = viewModelScope.launch { c.prefs.setOnboarded(false) }
    fun reset() = viewModelScope.launch { c.reset() }
}

@Composable
fun SettingsScreen(nav: Navigator) {
    val vm = appViewModel { SettingsViewModel(it) }
    val lookups by vm.lookups.collectAsState()
    val sync by vm.sync.collectAsState()
    val p = LocalPalette.current
    val s = lookups.settings
    var editPerson by remember { mutableStateOf<Pair<String?, PersonData>?>(null) }
    var editAccount by remember { mutableStateOf<Pair<String?, AccountData>?>(null) }
    var adjustAccount by remember { mutableStateOf<Item<AccountData>?>(null) }
    val operations by vm.operations.collectAsState()
    val money = rememberMoney(lookups.household.currency)
    var confirmReset by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        GhostButton(stringResource(R.string.tab_home), icon = R.drawable.ph_arrow_left, onClick = { nav.back() })
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, color = p.text)

        Section(stringResource(R.string.settings_household)) {
            lookups.persons.sortedBy { it.data.position }.forEach { person ->
                Row(Modifier.fillMaxWidth().clickable { editPerson = person.id to person.data }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val (bg, fg) = lookups.personColors(person.id, p)
                    Avatar(person.data.name, bg, fg, size = 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(person.data.name, color = if (person.data.active) p.text else p.muted)
                        Muted(stringResource(if (person.id == lookups.me) R.string.settings_you else R.string.settings_member), size = 12)
                    }
                }
            }
            GhostButton(stringResource(R.string.settings_add_person), icon = R.drawable.ph_plus, onClick = {
                editPerson = null to PersonData(name = "", position = lookups.persons.size)
            })
        }

        if (lookups.activePersons.size == 2 && lookups.me != null) SplitSection(lookups, vm)

        Section(stringResource(R.string.settings_accounts)) {
            lookups.accounts.forEach { account ->
                Row(Modifier.fillMaxWidth().clickable { editAccount = account.id to account.data }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhIcon(R.drawable.ph_bank, tint = p.muted)
                    Column(Modifier.weight(1f)) {
                        Text(account.data.name, color = if (account.data.archived) p.muted else p.text)
                        Muted(account.data.ownerId?.let { lookups.personName(it) } ?: stringResource(R.string.account_joint), size = 12)
                        val balance = accountBalanceAt(account, operations, LocalDate.now())
                        if (balance != null) {
                            Muted(stringResource(R.string.account_balance_current, money.format(balance),
                                LocalDate.parse(account.data.balanceDate).format(dayMonth)), size = 12)
                        }
                    }
                    PhIcon(R.drawable.ph_star, tint = if (s.defaultAccountId == account.id) p.accent else p.track, size = 18.dp,
                        modifier = Modifier.clickable { vm.setDefaultAccount(if (s.defaultAccountId == account.id) null else account.id) })
                }
            }
            Muted(stringResource(R.string.settings_accounts_hint), size = 12)
            ToggleRow(stringResource(R.string.settings_joint_mode), stringResource(R.string.settings_joint_mode_sub), lookups.household.jointAccountMode) {
                vm.setJointMode(it)
            }
            GhostButton(stringResource(R.string.settings_add_account), icon = R.drawable.ph_plus, onClick = { editAccount = null to AccountData(name = "") })
        }

        Section(stringResource(R.string.settings_budget)) {
            NavRow(R.drawable.ph_list_bullets, stringResource(R.string.settings_lines)) { nav.go(Routes.LINES) }
            NavRow(R.drawable.ph_repeat, stringResource(R.string.bills_title)) { nav.go(Routes.BILLS) }
            NavRow(R.drawable.ph_file_arrow_up, stringResource(R.string.imports_title)) { nav.go(Routes.IMPORTS) }
        }

        Section(stringResource(R.string.settings_preferences)) {
            Muted(stringResource(R.string.settings_theme), size = 12)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Segmented(listOf(ThemeMode.SYSTEM to stringResource(R.string.theme_system), ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ThemeMode.DARK to stringResource(R.string.theme_dark), ThemeMode.HOMEOS to stringResource(R.string.theme_homeos)), s.theme, vm::setTheme)
            }
            Muted(stringResource(R.string.settings_language), size = 12, modifier = Modifier.padding(top = 8.dp))
            val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "" }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Segmented(listOf("" to stringResource(R.string.theme_system), "fr" to "Français", "en" to "English"), current.take(2), { tag ->
                    AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
                })
            }
            fun askPermission() {
                if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            ToggleRow(stringResource(R.string.notif_budget), stringResource(R.string.notif_budget_sub, lookups.household.alertThresholdPct), s.notifyBudget) {
                vm.setNotifications(budget = it); if (it) askPermission()
            }
            ToggleRow(stringResource(R.string.notif_goals), stringResource(R.string.notif_goals_sub), s.notifyGoals) {
                vm.setNotifications(goals = it); if (it) askPermission()
            }
            ToggleRow(stringResource(R.string.notif_weekly), stringResource(R.string.notif_weekly_sub), s.notifyWeekly) {
                vm.setNotifications(weekly = it); if (it) askPermission()
            }
        }

        Section(stringResource(R.string.settings_server)) {
            Text(s.serverUrl ?: "—", color = p.text, style = MaterialTheme.typography.bodyMedium)
            Muted(
                when {
                    sync.third -> stringResource(R.string.sync_running)
                    s.lastReachable == false -> stringResource(R.string.sync_unreachable, sync.first)
                    sync.first > 0 -> stringResource(R.string.sync_pending, sync.first)
                    else -> stringResource(R.string.sync_up_to_date)
                } + if (sync.second > 0) " · " + stringResource(R.string.sync_errors, sync.second) else "",
                size = 12,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(stringResource(R.string.sync_now), icon = R.drawable.ph_arrow_clockwise, onClick = vm::syncNow)
                SecondaryButton(stringResource(R.string.settings_switch_person), icon = R.drawable.ph_user, onClick = vm::switchPerson)
            }
            SecondaryButton(stringResource(R.string.settings_reset), icon = R.drawable.ph_trash, color = p.alert, onClick = { confirmReset = true })
        }
        UpdateSection(vm)
    }

    editPerson?.let { (id, data) ->
        TextDialog(stringResource(R.string.settings_person), data.name, onDismiss = { editPerson = null },
            extra = if (id != null && id != lookups.me) ({ ToggleRow(stringResource(R.string.settings_person_active), null, data.active) { a -> editPerson = id to data.copy(active = a) } }) else null,
        ) { name -> vm.savePerson(id, data.copy(name = name)); editPerson = null }
    }
    editAccount?.let { (id, data) ->
        AccountDialog(id, data, lookups, vm, onAdjust = { adjustAccount = lookups.accounts.firstOrNull { it.id == id } }) { editAccount = null }
    }
    adjustAccount?.let { account -> BalanceDialog(account, operations, lookups.household.currency, vm) { adjustAccount = null } }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.settings_reset)) },
            text = { Text(stringResource(R.string.settings_reset_body)) },
            confirmButton = { TextButton(onClick = { vm.reset(); confirmReset = false }) { Text(stringResource(R.string.settings_reset_confirm)) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun SplitSection(lookups: Lookups, vm: SettingsViewModel) {
    val p = LocalPalette.current
    val me = lookups.me!!
    val partner = lookups.others().first()
    val split = lookups.household.defaultSplit
    val custom = split.isNotEmpty()
    val total = split.values.sum().coerceAtLeast(1)
    val mine = if (custom) (split[me] ?: 0) * 100 / total else 50
    var slider by remember(mine) { mutableStateOf(mine.toFloat()) }
    Section(stringResource(R.string.settings_split)) {
        Segmented(listOf(false to stringResource(R.string.split_even_short), true to stringResource(R.string.split_custom)), custom, { c ->
            vm.setSplit(if (c) mapOf(me to 50, partner.id to 50) else emptyMap())
        })
        if (custom) {
            Text("${lookups.personName(me)} ${slider.toInt()} % · ${partner.data.name} ${100 - slider.toInt()} %", color = p.text)
            Slider(slider, { slider = Math.round(it).toFloat() }, valueRange = 10f..90f, steps = 79,
                onValueChangeFinished = { vm.setSplit(mapOf(me to slider.toInt(), partner.id to 100 - slider.toInt())) })
        } else {
            Muted(stringResource(R.string.split_even_sub), size = 12)
        }
    }
}

@Composable
private fun AccountDialog(
    id: String?, data: AccountData, lookups: Lookups, vm: SettingsViewModel, onAdjust: () -> Unit, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(data.name) }
    var bank by remember { mutableStateOf(data.bank.orEmpty()) }
    var owner by remember { mutableStateOf(data.ownerId) }
    var kind by remember { mutableStateOf(data.kind) }
    var archived by remember { mutableStateOf(data.archived) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_account)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.field_name)) })
                OutlinedTextField(bank, { bank = it }, singleLine = true, label = { Text(stringResource(R.string.field_bank)) })
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segmented(listOf("checking" to stringResource(R.string.account_checking), "savings" to stringResource(R.string.account_savings),
                        "card" to stringResource(R.string.account_card)), kind, { kind = it })
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Segmented(listOf<Pair<String?, String>>(null to stringResource(R.string.account_joint)) +
                        lookups.activePersons.map { it.id to it.data.name }, owner, { owner = it })
                }
                if (id != null) ToggleRow(stringResource(R.string.field_archived), null, archived) { archived = it }
                if (id != null) {
                    GhostButton(stringResource(R.string.account_adjust_balance), onClick = {
                        onDismiss()
                        onAdjust()
                    })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                vm.saveAccount(id, data.copy(name = name.trim(), bank = bank.trim().ifEmpty { null }, ownerId = owner, kind = kind, archived = archived))
                onDismiss()
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")

/**
 * « Ajuster au solde de la banque » : date (pas dans le futur) et solde donné par la banque.
 * Affiche l'écart avec le solde calculé à cette date ; « Retirer » efface le recalage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BalanceDialog(
    account: Item<AccountData>, operations: List<Item<OperationData>>, currency: String, vm: SettingsViewModel, onDismiss: () -> Unit,
) {
    val money = rememberMoney(currency)
    val today = LocalDate.now()
    var day by remember { mutableStateOf(today) }
    var text by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    val entered = Money.parseOrNull(text)
    val computed = accountBalanceAt(account, operations, day)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_adjust_balance)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted(stringResource(R.string.account_balance_hint), size = 12)
                GhostButton(stringResource(R.string.account_balance_date) + " : " + day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    onClick = { pickDate = true })
                OutlinedTextField(text, { text = it }, singleLine = true, isError = text.isNotBlank() && entered == null,
                    label = { Text(stringResource(R.string.field_balance)) })
                if (entered != null && computed != null) {
                    val gap = entered - computed
                    Muted(stringResource(R.string.account_balance_gap, money.format(computed), day.format(dayMonth),
                        (if (gap > 0) "+" else "") + money.format(gap)), size = 13)
                }
                if (account.data.balanceDate != null) {
                    GhostButton(stringResource(R.string.account_balance_clear), onClick = {
                        vm.saveAccount(account.id, account.data.copy(balanceDate = null, balanceAmount = null))
                        onDismiss()
                    })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = entered != null && !day.isAfter(today), onClick = {
                vm.saveAccount(account.id, account.data.copy(balanceDate = day.toString(), balanceAmount = entered))
                onDismiss()
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    if (pickDate) {
        val todayMs = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMs
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}

@Composable
fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.field_name)) })
                extra?.invoke()
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim()) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Version installée et mise à jour depuis le serveur (ADR-047). */
@Composable
private fun UpdateSection(vm: SettingsViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val state by vm.update.collectAsState()
    // Version à installer une fois l'autorisation « sources inconnues » accordée.
    var awaitingPermission by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var explain by remember { mutableStateOf(false) }
    val unknownSources = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val info = awaitingPermission
        awaitingPermission = null
        if (info != null && vm.canInstall()) vm.installUpdate(info)
    }
    fun start(info: AppUpdateInfo) {
        if (vm.canInstall()) {
            vm.installUpdate(info)
        } else {
            awaitingPermission = info
            explain = true
        }
    }

    Section(stringResource(R.string.settings_app)) {
        Text(
            stringResource(R.string.update_version, BuildConfigInfo.versionName(context), BuildConfigInfo.versionCode(context)),
            color = p.text, style = MaterialTheme.typography.bodyMedium,
        )
        val checkButton: @Composable () -> Unit = {
            SecondaryButton(stringResource(R.string.update_check), icon = R.drawable.ph_arrow_clockwise, onClick = { vm.checkUpdate() })
        }
        when (val st = state) {
            UpdateState.Idle -> checkButton()
            UpdateState.Checking -> Muted(stringResource(R.string.update_checking), size = 12)
            UpdateState.UpToDate -> {
                Muted(stringResource(R.string.update_up_to_date), size = 12)
                checkButton()
            }
            UpdateState.NoneOnServer -> {
                Muted(stringResource(R.string.update_none), size = 12)
                checkButton()
            }
            is UpdateState.Available -> {
                Text(stringResource(R.string.update_available, st.info.versionName), color = p.accent, style = MaterialTheme.typography.bodyMedium)
                if (st.info.notes.isNotBlank()) {
                    Muted(stringResource(R.string.update_notes), size = 12)
                    Muted(st.info.notes, size = 12, maxLines = 12)
                }
                AccentButton(stringResource(R.string.update_install), icon = R.drawable.ph_download_simple, onClick = { start(st.info) })
            }
            is UpdateState.Downloading -> {
                Muted(stringResource(R.string.update_downloading, (st.progress * 100).toInt()), size = 12)
                ProgressBar(st.progress)
            }
            is UpdateState.Verifying -> Muted(stringResource(R.string.update_verifying), size = 12)
            is UpdateState.Installing -> Muted(stringResource(R.string.update_installing), size = 12)
            is UpdateState.Failed -> {
                val reason = stringResource(
                    when (st.error) {
                        UpdateError.UNREACHABLE -> R.string.update_err_unreachable
                        UpdateError.DOWNLOAD -> R.string.update_err_download
                        UpdateError.CHECKSUM -> R.string.update_err_checksum
                        UpdateError.PACKAGE -> R.string.update_err_package
                        UpdateError.SIGNATURE -> R.string.update_err_signature
                        UpdateError.INSTALL -> R.string.update_err_install
                    },
                )
                Text(reason + (st.detail?.let { " ($it)" } ?: ""), color = p.alert, style = MaterialTheme.typography.bodySmall)
                val info = st.info
                if (info != null && st.error != UpdateError.SIGNATURE) {
                    SecondaryButton(stringResource(R.string.update_retry), icon = R.drawable.ph_arrow_clockwise, onClick = { start(info) })
                } else {
                    checkButton()
                }
            }
        }
    }

    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false; awaitingPermission = null },
            title = { Text(stringResource(R.string.update_permission_title)) },
            text = { Text(stringResource(R.string.update_permission_body)) },
            confirmButton = {
                TextButton(onClick = { explain = false; unknownSources.launch(vm.unknownSourcesIntent()) }) {
                    Text(stringResource(R.string.update_permission_open))
                }
            },
            dismissButton = { TextButton(onClick = { explain = false; awaitingPermission = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted)
        content()
    }
}

@Composable
private fun NavRow(icon: Int, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PhIcon(icon, tint = p.muted)
        Text(label, Modifier.weight(1f), color = p.text)
        PhIcon(R.drawable.ph_caret_right, tint = p.faint, size = 16.dp)
    }
}


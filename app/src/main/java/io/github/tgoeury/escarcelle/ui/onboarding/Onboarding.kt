package io.github.tgoeury.escarcelle.ui.onboarding

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.model.Entity
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.AccentButton
import io.github.tgoeury.escarcelle.ui.components.GhostButton
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.NCard
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.SecondaryButton
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.rememberLocalNetworkAccess
import io.github.tgoeury.escarcelle.ui.theme.HomeosTokens
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.appBackground
import io.github.tgoeury.escarcelle.ui.theme.shape
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lien d'appairage du QR code : escarcelle://pair?url=…&code=… */
data class PairLink(val url: String, val code: String) {
    companion object {
        fun parse(text: String?): PairLink? {
            val uri = text?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
            if (uri.scheme != "escarcelle" || uri.host != "pair") return null
            val url = uri.getQueryParameter("url") ?: return null
            val code = uri.getQueryParameter("code") ?: return null
            return PairLink(url, code)
        }
    }
}

enum class PairError { UNREACHABLE, BAD_CODE, INCOMPATIBLE, LOCAL_NETWORK }

class OnboardingViewModel(private val c: AppContainer) : ViewModel() {
    val lookups: StateFlow<Lookups> = lookupsFlow(c).stateIn(viewModelScope, SharingStarted.Eagerly, Lookups())
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<PairError?>(null)
    val step = MutableStateFlow(0)

    init {
        viewModelScope.launch { if (c.prefs.current().paired) step.value = 1 }
    }

    fun pair(url: String, code: String) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            error.value = null
            when (c.pair(url, code)) {
                AppContainer.PairResult.Ok -> step.value = 1
                AppContainer.PairResult.BadCode -> error.value = PairError.BAD_CODE
                AppContainer.PairResult.Unreachable -> error.value = PairError.UNREACHABLE
                is AppContainer.PairResult.Incompatible -> error.value = PairError.INCOMPATIBLE
            }
            busy.value = false
        }
    }

    fun choose(personId: String) = viewModelScope.launch { c.prefs.setPerson(personId) }

    fun addPerson(name: String) = viewModelScope.launch {
        val position = lookups.value.persons.size
        val id = c.repository.save(Entity.PERSON, PersonData(name.trim(), position = position), PersonData.serializer())
        c.prefs.setPerson(id)
    }

    fun setSplit(weights: Map<String, Int>) = viewModelScope.launch {
        c.repository.saveHousehold(c.repository.householdNow().copy(defaultSplit = weights))
    }

    fun next() {
        step.value += 1
    }

    fun back() {
        if (step.value > 1) step.value -= 1
    }

    fun finish() = viewModelScope.launch {
        c.prefs.setOnboarded(true)
        c.syncNow()
    }
}

@Composable
fun OnboardingScreen(link: PairLink?) {
    val vm = appViewModel { OnboardingViewModel(it) }
    val step by vm.step.collectAsState()
    val lookups by vm.lookups.collectAsState()
    val p = LocalPalette.current
    // Android 17+ : sans accès au réseau local, le serveur de la maison est injoignable.
    val withLocalNetwork = rememberLocalNetworkAccess { vm.error.value = PairError.LOCAL_NETWORK }
    LaunchedEffect(link) { if (link != null && step == 0) withLocalNetwork { vm.pair(link.url, link.code) } }

    Column(
        Modifier.fillMaxSize().appBackground(p).systemBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(p.shape(2.dp, 0.dp)).background(if (i <= step) p.accent else p.track))
            }
        }
        when (step) {
            0 -> ConnectStep(vm, withLocalNetwork)
            1 -> WhoStep(vm, lookups)
            else -> SplitStep(vm, lookups)
        }
    }
}

@Composable
private fun ConnectStep(vm: OnboardingViewModel, withLocalNetwork: (() -> Unit) -> Unit) {
    val p = LocalPalette.current
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(56.dp).clip(p.shape(14.dp)).background(p.accentContainer), contentAlignment = Alignment.Center) {
            PhIcon(R.drawable.ph_wallet, tint = p.onAccentContainer, size = 28.dp)
        }
        Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.headlineLarge, color = p.text)
        Muted(stringResource(R.string.onb_welcome_body), size = 15)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentButton(
            stringResource(R.string.onb_scan_qr), icon = R.drawable.ph_qr_code, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = {
                val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(context, options).startScan().addOnSuccessListener { barcode ->
                    PairLink.parse(barcode.rawValue)?.let { link ->
                        url = link.url
                        code = link.code
                        withLocalNetwork { vm.pair(link.url, link.code) }
                    }
                }
            },
        )
        Muted(stringResource(R.string.onb_or_manual), size = 13, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(
            value = url, onValueChange = { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.onb_server_address)) },
            placeholder = { Text("http://192.168.1.19:8100") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            value = code, onValueChange = { v -> code = v.filter(Char::isDigit).take(6) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.onb_pairing_code)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        error?.let {
            Text(
                stringResource(
                    when (it) {
                        PairError.UNREACHABLE -> R.string.onb_error_unreachable
                        PairError.BAD_CODE -> R.string.onb_error_code
                        PairError.INCOMPATIBLE -> R.string.onb_error_incompatible
                        PairError.LOCAL_NETWORK -> R.string.onb_error_local_network
                    },
                ),
                color = p.alert, style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                Muted(stringResource(R.string.onb_connecting))
            }
        }
        AccentButton(
            stringResource(R.string.onb_connect), enabled = !busy && url.isNotBlank() && code.length == 6,
            modifier = Modifier.fillMaxWidth(), onClick = { withLocalNetwork { vm.pair(url, code) } },
        )
        Muted(stringResource(R.string.onb_connect_hint), size = 12)
    }
}

@Composable
private fun WhoStep(vm: OnboardingViewModel, lookups: Lookups) {
    val p = LocalPalette.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.onb_who_title), style = MaterialTheme.typography.headlineMedium, color = p.text)
        Muted(stringResource(R.string.onb_who_body), size = 14)
        lookups.activePersons.forEach { person ->
            val selected = person.id == lookups.me
            NCard(onClick = { vm.choose(person.id) }, modifier = Modifier.fillMaxWidth()
                .then(if (selected) Modifier.border(1.dp, p.accent, p.shape(8.dp)) else Modifier)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(16.dp).clip(CircleShape).border(1.5.dp, if (selected) p.accent else p.divider, CircleShape)
                        .padding(4.dp).clip(CircleShape).background(if (selected) p.accent else p.surface))
                    Text(person.data.name, style = MaterialTheme.typography.bodyLarge, color = p.text)
                }
            }
        }
        if (adding || lookups.activePersons.isEmpty()) {
            OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.onb_your_name)) })
            SecondaryButton(stringResource(R.string.onb_add_me), icon = R.drawable.ph_plus, onClick = {
                if (name.isNotBlank()) {
                    vm.addPerson(name)
                    name = ""
                    adding = false
                }
            })
        } else {
            GhostButton(stringResource(R.string.onb_not_listed), icon = R.drawable.ph_plus, onClick = { adding = true })
        }
    }
    AccentButton(stringResource(R.string.action_continue), enabled = lookups.me != null, modifier = Modifier.fillMaxWidth(), onClick = vm::next)
}

@Composable
private fun SplitStep(vm: OnboardingViewModel, lookups: Lookups) {
    val p = LocalPalette.current
    val me = lookups.me
    val partner = lookups.others().firstOrNull()
    val current = lookups.household.defaultSplit
    var custom by remember { mutableStateOf(current.isNotEmpty() && current.values.toSet().size > 1) }
    var myShare by remember { mutableFloatStateOf(((me?.let { current[it] } ?: 50).toFloat()).coerceIn(10f, 90f)) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.onb_split_title), style = MaterialTheme.typography.headlineMedium, color = p.text)
        if (me == null || partner == null) {
            Muted(stringResource(R.string.onb_split_alone), size = 14)
        } else {
            Muted(stringResource(R.string.onb_split_body), size = 14)
            SplitOption(stringResource(R.string.split_even), stringResource(R.string.split_even_sub), !custom) { custom = false }
            SplitOption(stringResource(R.string.split_custom), stringResource(R.string.split_custom_sub), custom) { custom = true }
            if (custom) {
                Text("${lookups.personName(me)} ${myShare.toInt()} % · ${partner.data.name} ${100 - myShare.toInt()} %", color = p.text)
                Slider(myShare, { myShare = Math.round(it).toFloat() }, valueRange = 10f..90f, steps = 79)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccentButton(stringResource(R.string.onb_start), modifier = Modifier.fillMaxWidth(), onClick = {
            if (me != null && partner != null) {
                vm.setSplit(if (custom) mapOf(me to myShare.toInt(), partner.id to 100 - myShare.toInt()) else emptyMap())
            }
            vm.finish()
        })
        GhostButton(stringResource(R.string.action_back), onClick = vm::back, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SplitOption(label: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    NCard(onClick = onClick, modifier = Modifier.fillMaxWidth().then(if (selected) Modifier.border(1.dp, p.accent, p.shape(8.dp, HomeosTokens.CUT_LG)) else Modifier)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = p.text)
        Muted(sub, size = 12)
    }
}

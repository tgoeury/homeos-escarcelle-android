package io.github.tgoeury.escarcelle.ui.activity

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.Navigator
import io.github.tgoeury.escarcelle.ui.appViewModel
import io.github.tgoeury.escarcelle.ui.components.Muted
import io.github.tgoeury.escarcelle.ui.components.OperationRow
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.components.Segmented
import io.github.tgoeury.escarcelle.ui.components.dayLabel
import io.github.tgoeury.escarcelle.ui.components.rememberMoney
import io.github.tgoeury.escarcelle.ui.editor.EditorViewModel
import io.github.tgoeury.escarcelle.ui.lookupsFlow
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** Filtres de l'activité : tout, partagé, une personne, ou un compte (« acc:<id> »). */
data class ActivityUi(
    val lookups: Lookups = Lookups(),
    val groups: List<Pair<LocalDate, List<Item<OperationData>>>> = emptyList(),
    val count: Int = 0,
    val netOut: Long = 0,
    val query: String = "",
    val filter: String = "all",
)

class ActivityViewModel(c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow("all")
    val ui: StateFlow<ActivityUi> = combine(lookupsFlow(c), c.repository.operations, query, filter) { lookups, ops, q, f ->
        val needle = EditorViewModel.normalizeMerchant(q)
        val filtered = ops.filter { item ->
            val op = item.data
            val matchesFilter = when {
                f == "all" -> true
                f == "shared" -> op.shared
                f.startsWith("acc:") -> op.accountId == f.removePrefix("acc:")
                else -> op.paidBy == f
            }
            val haystack = listOfNotNull(op.origin, op.note) + op.allocations.mapNotNull { lookups.line(it.budgetLineId)?.data?.name }
            matchesFilter && (needle.isEmpty() || haystack.any { EditorViewModel.normalizeMerchant(it).contains(needle) })
        }.sortedWith(compareByDescending<Item<OperationData>> { it.data.date }.thenByDescending { it.updatedAt })
        ActivityUi(
            lookups = lookups,
            groups = filtered.groupBy { LocalDate.parse(it.data.date) }.toList(),
            count = filtered.size,
            netOut = filtered.sumOf {
                when (it.data.kind) {
                    "expense" -> it.data.amount
                    "refund" -> -it.data.amount
                    else -> 0
                }
            },
            query = q,
            filter = f,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActivityUi())
}

@Composable
fun ActivityScreen(nav: Navigator) {
    val vm = appViewModel { ActivityViewModel(it) }
    val ui by vm.ui.collectAsState()
    val p = LocalPalette.current
    val money = rememberMoney(ui.lookups.household.currency)
    val lookups = ui.lookups

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                Text(stringResource(R.string.tab_activity), style = MaterialTheme.typography.headlineMedium, color = p.text)
                OutlinedTextField(
                    ui.query, { vm.query.value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { PhIcon(R.drawable.ph_magnifying_glass, tint = p.muted, size = 18.dp) },
                    placeholder = { Text(stringResource(R.string.activity_search)) },
                )
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    val options = buildList {
                        add("all" to stringResource(R.string.filter_all))
                        add("shared" to stringResource(R.string.filter_shared))
                        lookups.activePersons.forEach { add(it.id to it.data.name) }
                        lookups.accounts.filter { !it.data.archived }.forEach { add("acc:${it.id}" to it.data.name) }
                    }
                    Segmented(options, ui.filter, { vm.filter.value = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Muted(stringResource(R.string.activity_count, ui.count))
                    Muted(stringResource(R.string.activity_net_spent, money.format(ui.netOut)))
                }
            }
        }
        if (ui.groups.isEmpty()) {
            item { Muted(stringResource(if (ui.query.isBlank()) R.string.activity_empty else R.string.activity_no_match), modifier = Modifier.padding(vertical = 32.dp)) }
        }
        ui.groups.forEach { (day, items) ->
            item(key = "h-$day") {
                Text(dayLabel(day).uppercase(), style = MaterialTheme.typography.labelSmall, color = p.muted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            }
            items(items, key = { it.id }) { item -> OperationRow(item, lookups, onClick = { nav.edit(item.id) }) }
        }
    }
}

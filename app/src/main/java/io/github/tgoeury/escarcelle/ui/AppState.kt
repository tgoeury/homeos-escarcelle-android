package io.github.tgoeury.escarcelle.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tgoeury.escarcelle.AppContainer
import io.github.tgoeury.escarcelle.EscarcelleApp
import io.github.tgoeury.escarcelle.data.activeIds
import io.github.tgoeury.escarcelle.data.model.AccountData
import io.github.tgoeury.escarcelle.data.model.BudgetLineData
import io.github.tgoeury.escarcelle.data.model.HouseholdData
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.PersonData
import io.github.tgoeury.escarcelle.data.prefs.Settings
import io.github.tgoeury.escarcelle.ui.theme.Palette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Référentiels dont presque tous les écrans ont besoin. */
data class Lookups(
    val household: HouseholdData = HouseholdData(),
    val persons: List<Item<PersonData>> = emptyList(),
    val lines: List<Item<BudgetLineData>> = emptyList(),
    val accounts: List<Item<AccountData>> = emptyList(),
    val settings: Settings = Settings(),
) {
    val me: String? get() = settings.personId
    val activePersons: List<Item<PersonData>> get() = persons.filter { it.data.active }.sortedBy { it.data.position }
    val activeIds: List<String> get() = persons.activeIds()
    private val lineById = lines.associateBy { it.id }
    private val personById = persons.associateBy { it.id }

    fun line(id: String?): Item<BudgetLineData>? = id?.let(lineById::get)
    fun person(id: String?): Item<PersonData>? = id?.let(personById::get)
    fun personName(id: String?): String = person(id)?.data?.name ?: "?"
    fun account(id: String?): Item<AccountData>? = accounts.firstOrNull { it.id == id }

    /** Lignes utilisables (non archivées), parentes puis leurs sous-lignes, dans l'ordre choisi. */
    fun ordered(kind: String): List<Item<BudgetLineData>> {
        val live = lines.filter { it.data.kind == kind && !it.data.archived }
        val parents = live.filter { it.data.parentId == null }.sortedBy { it.data.position }
        return parents.flatMap { parent -> listOf(parent) + live.filter { it.data.parentId == parent.id }.sortedBy { it.data.position } }
    }

    fun topLevel(kind: String = "expense") = lines.filter { it.data.kind == kind && it.data.parentId == null && !it.data.archived }
        .sortedBy { it.data.position }

    fun children(parentId: String) = lines.filter { it.data.parentId == parentId && !it.data.archived }.sortedBy { it.data.position }

    /** Couleur d'une personne : la personne courante en accent, les autres en neutre. */
    fun personColors(id: String?, p: Palette): Pair<Color, Color> =
        if (id != null && id == me) p.accentContainer to p.onAccentContainer else p.neutralChip to p.onNeutralChip

    fun others(): List<Item<PersonData>> = activePersons.filter { it.id != me }
}

fun lookupsFlow(c: AppContainer): Flow<Lookups> = combine(
    c.repository.household, c.repository.persons, c.repository.lines, c.repository.accounts, c.prefs.settings,
) { household, persons, lines, accounts, settings -> Lookups(household, persons, lines, accounts, settings) }

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as EscarcelleApp).container

@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = appContainer()
    return viewModel(key = key) { create(container) }
}

package io.github.tgoeury.escarcelle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.ui.activity.ActivityScreen
import io.github.tgoeury.escarcelle.ui.budgets.BudgetsScreen
import io.github.tgoeury.escarcelle.ui.budgets.LineDetailScreen
import io.github.tgoeury.escarcelle.ui.components.PhIcon
import io.github.tgoeury.escarcelle.ui.editor.EditorPreset
import io.github.tgoeury.escarcelle.ui.editor.EditorSheet
import io.github.tgoeury.escarcelle.ui.home.HomeScreen
import io.github.tgoeury.escarcelle.ui.insights.InsightsScreen
import io.github.tgoeury.escarcelle.ui.settings.LinesScreen
import io.github.tgoeury.escarcelle.ui.settings.SettingsScreen
import io.github.tgoeury.escarcelle.ui.theme.HomeosTokens
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.appBackground
import io.github.tgoeury.escarcelle.ui.theme.shape

object Routes {
    const val HOME = "home"
    const val ACTIVITY = "activity"
    const val BUDGETS = "budgets"
    const val INSIGHTS = "insights"
    const val SETTINGS = "settings"
    const val LINES = "lines"
    const val LINE = "line/{id}"
    const val BILLS = "bills"
    const val GOAL = "goal/{id}"
    const val IMPORTS = "imports"
    const val SCAN = "scan"

    fun line(id: String) = "line/$id"
    fun goal(id: String) = "goal/$id"
    val tabs = setOf(HOME, ACTIVITY, BUDGETS, INSIGHTS)
}

/** Ouverture de l'éditeur : opération existante, ou nouvelle avec un préremplissage. */
data class EditRequest(val operationId: String? = null, val preset: EditorPreset? = null)

class Navigator(val nav: NavHostController, private val openEditor: (EditRequest) -> Unit) {
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun tab(route: String) = nav.navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    fun back() = nav.popBackStack()
    fun edit(operationId: String) = openEditor(EditRequest(operationId))
    fun add(preset: EditorPreset? = null) = openEditor(EditRequest(null, preset))
}

@Composable
fun MainScreen() {
    val nav = rememberNavController()
    var editing by remember { mutableStateOf<EditRequest?>(null) }
    val navigator = Navigator(nav) { editing = it }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: Routes.HOME
    val p = LocalPalette.current
    // Écran demandé de l'extérieur (notification de mise à jour → Réglages).
    val container = appContainer()
    val pending by container.pendingRoute.collectAsState()
    LaunchedEffect(pending) {
        pending?.let {
            navigator.go(it)
            container.pendingRoute.value = null
        }
    }

    Box(Modifier.fillMaxSize().appBackground(p)) {
        Column(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.weight(1f)) {
                composable(Routes.HOME) { HomeScreen(navigator) }
                composable(Routes.ACTIVITY) { ActivityScreen(navigator) }
                composable(Routes.BUDGETS) { BudgetsScreen(navigator) }
                composable(Routes.INSIGHTS) { InsightsScreen(navigator) }
                composable(Routes.SETTINGS) { SettingsScreen(navigator) }
                composable(Routes.LINES) { LinesScreen(navigator) }
                composable(Routes.LINE) { LineDetailScreen(navigator, it.arguments?.getString("id").orEmpty()) }
                extraRoutes(navigator)
            }
            if (route in Routes.tabs) BottomBar(route, navigator)
        }
        if (route in setOf(Routes.HOME, Routes.ACTIVITY, Routes.BUDGETS)) {
            AddButton(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 96.dp)) { navigator.add() }
        }
    }
    editing?.let { request ->
        EditorSheet(request.operationId, request.preset, onDismiss = { editing = null })
    }
}

@Composable
private fun AddButton(modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    // En homeOS, accentContainer est translucide (--hos-cyan-dim) : le bouton flotterait au-dessus
    // du contenu sans le masquer. Il prend donc le fond plein du .btn-primary homeOS du web.
    val fill = if (p.hud) p.accent else p.accentContainer
    val tint = if (p.hud) p.bg else p.onAccentContainer
    Box(
        modifier.size(56.dp).shadow(12.dp, p.shape(16.dp, HomeosTokens.CUT_MD), ambientColor = p.accent, spotColor = p.accent)
            .clip(p.shape(16.dp, HomeosTokens.CUT_MD)).background(fill).border(1.dp, p.accent, p.shape(16.dp, HomeosTokens.CUT_MD))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PhIcon(R.drawable.ph_plus, tint = tint, size = 24.dp, description = stringResource(R.string.action_add))
    }
}

@Composable
private fun BottomBar(route: String, navigator: Navigator) {
    val p = LocalPalette.current
    val tabs = listOf(
        Triple(Routes.HOME, R.string.tab_home, R.drawable.ph_house to R.drawable.ph_house_fill),
        Triple(Routes.ACTIVITY, R.string.tab_activity, R.drawable.ph_list_bullets to R.drawable.ph_list_bullets_fill),
        Triple(Routes.BUDGETS, R.string.tab_budgets, R.drawable.ph_chart_pie_slice to R.drawable.ph_chart_pie_slice_fill),
        Triple(Routes.INSIGHTS, R.string.tab_insights, R.drawable.ph_chart_line_up to R.drawable.ph_chart_line_up_fill),
    )
    Row(
        Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        tabs.forEach { (target, label, icons) ->
            val on = route == target
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(p.shape(12.dp)).clickable { navigator.tab(target) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.clip(p.shape(14.dp)).background(if (on) p.accentContainer else p.surface).padding(horizontal = 18.dp, vertical = 3.dp)) {
                    PhIcon(if (on) icons.second else icons.first, tint = if (on) p.accent else p.muted, size = 20.dp)
                }
                Text(stringResource(label), color = if (on) p.accent else p.muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp))
            }
        }
    }
}

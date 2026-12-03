package io.github.tgoeury.escarcelle.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tgoeury.escarcelle.ui.goals.GoalDetailScreen
import io.github.tgoeury.escarcelle.ui.imports.ImportDetailScreen
import io.github.tgoeury.escarcelle.ui.imports.ImportsScreen
import io.github.tgoeury.escarcelle.ui.recurring.BillsScreen

/** Écrans secondaires (factures, objectifs, relevés, capture). */
fun NavGraphBuilder.extraRoutes(navigator: Navigator) {
    composable(Routes.BILLS) { BillsScreen(navigator) }
    composable(Routes.GOAL) { GoalDetailScreen(navigator, it.arguments?.getString("id").orEmpty()) }
    composable(Routes.IMPORTS) { ImportsScreen(navigator) }
    composable("imports/{id}") { ImportDetailScreen(navigator, it.arguments?.getString("id").orEmpty()) }
}

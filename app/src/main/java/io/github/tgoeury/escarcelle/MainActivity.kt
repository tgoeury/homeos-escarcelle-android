package io.github.tgoeury.escarcelle

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import io.github.tgoeury.escarcelle.data.prefs.Settings
import io.github.tgoeury.escarcelle.ui.MainScreen
import io.github.tgoeury.escarcelle.ui.onboarding.OnboardingScreen
import io.github.tgoeury.escarcelle.ui.onboarding.PairLink
import io.github.tgoeury.escarcelle.ui.rememberLocalNetworkAccess
import io.github.tgoeury.escarcelle.ui.theme.EscarcelleTheme
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.Palette
import io.github.tgoeury.escarcelle.ui.theme.appBackground
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val pairLink = mutableStateOf<PairLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pairLink.value = PairLink.parse(intent?.dataString)
        val container = (application as EscarcelleApp).container
        openRoute(intent)
        setContent {
            val settings by container.prefs.settings.collectAsState(initial = null)
            val current = settings
            EscarcelleTheme(current?.theme ?: io.github.tgoeury.escarcelle.data.prefs.ThemeMode.SYSTEM) {
                val palette = LocalPalette.current
                SideEffect { matchWindow(palette) }
                Box(Modifier.fillMaxSize().appBackground(palette)) {
                    when {
                        current == null -> Unit // préférences en cours de lecture (quelques ms)
                        !current.paired || !current.onboarded || current.personId == null -> OnboardingScreen(pairLink.value)
                        else -> {
                            // Appairé avant Android 17, ou permission retirée depuis : la redemander,
                            // sinon la synchronisation échoue sans explication.
                            // Puis l'autorisation de notifier (Android 13+) : sans elle, alertes de budget
                            // et résumé hebdomadaire sont abandonnés sans bruit (ADR-020).
                            val askNotifications = rememberNotificationAccess(current) { container.scope.launch { container.notifyNow() } }
                            val withLocalNetwork = rememberLocalNetworkAccess(onDenied = askNotifications)
                            LaunchedEffect(Unit) {
                                withLocalNetwork {
                                    lifecycleScope.launch { container.syncNow() }
                                    askNotifications()
                                }
                            }
                            MainScreen()
                        }
                    }
                }
            }
        }
    }

    /**
     * Demande POST_NOTIFICATIONS si une notification est activée et que la permission manque.
     * Les interrupteurs des réglages sont actifs par défaut : sans cette demande, la permission
     * n'était sollicitée qu'en les réactivant à la main, et aucune notification ne partait.
     */
    @Composable
    private fun rememberNotificationAccess(settings: Settings, onGranted: () -> Unit): () -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) onGranted() }
        val wanted = settings.notifyBudget || settings.notifyGoals || settings.notifyWeekly
        return remember(launcher, wanted) {
            {
                val missing = Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (wanted && missing) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    /**
     * Barres système et fond de fenêtre selon le thème de l'app, pas celui du téléphone :
     * un thème sombre (Sombre, homeOS) sur un téléphone en mode clair garderait sinon des
     * icônes sombres, invisibles sur son fond.
     */
    private var windowDark: Boolean? = null
    private fun matchWindow(p: Palette) {
        window.setBackgroundDrawable(p.bg.toArgb().toDrawable())
        if (windowDark == p.isDark) return
        windowDark = p.isDark
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (p.isDark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        PairLink.parse(intent.dataString)?.let { pairLink.value = it }
        openRoute(intent)
    }

    /** Notification de mise à jour : ouvrir directement les Réglages. */
    private fun openRoute(intent: Intent?) {
        intent?.getStringExtra(EXTRA_ROUTE)?.let { (application as EscarcelleApp).container.pendingRoute.value = it }
    }

    companion object {
        const val EXTRA_ROUTE = "io.github.tgoeury.escarcelle.ROUTE"
    }
}

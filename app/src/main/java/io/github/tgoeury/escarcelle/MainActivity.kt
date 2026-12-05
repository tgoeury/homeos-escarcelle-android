package io.github.tgoeury.escarcelle

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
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
                            val withLocalNetwork = rememberLocalNetworkAccess()
                            LaunchedEffect(Unit) { withLocalNetwork { lifecycleScope.launch { container.syncNow() } } }
                            MainScreen()
                        }
                    }
                }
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

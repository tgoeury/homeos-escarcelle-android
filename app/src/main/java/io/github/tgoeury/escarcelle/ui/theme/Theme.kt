package io.github.tgoeury.escarcelle.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.prefs.ThemeMode

/** Jetons du système Nocturne (docs/design.md) : thème sombre d'origine, thème clair dérivé. */
@Immutable
data class Palette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    /** Mise en avant : dépassements, montants en « + ». */
    val accentHigh: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val divider: Color,
    /** Fond des jauges. */
    val track: Color,
    val neutralChip: Color,
    val onNeutralChip: Color,
    val scrim: Color,
)

val DarkPalette = Palette(
    isDark = true,
    bg = Color(0xFF161826),
    surface = Color(0xFF232532),
    text = Color(0xFFE9E9ED),
    muted = Color(0xFF9397AB),
    faint = Color(0xFF75798C),
    accent = Color(0xFF9184D9),
    accentHigh = Color(0xFFD2CEFD),
    accentContainer = Color(0xFF2B2741),
    onAccentContainer = Color(0xFFD2CEFD),
    divider = Color(0x29E9E9ED),
    track = Color(0xFF3F424D),
    neutralChip = Color(0xFF595D6C),
    onNeutralChip = Color(0xFFF3F5FE),
    scrim = Color(0xB3292B31),
)

val LightPalette = Palette(
    isDark = false,
    bg = Color(0xFFF7F7FB),
    surface = Color(0xFFFFFFFF),
    text = Color(0xFF1C1E29),
    muted = Color(0xFF595D6C),
    faint = Color(0xFF75798C),
    accent = Color(0xFF6B5FB3),
    accentHigh = Color(0xFF5D5294),
    accentContainer = Color(0xFFE7E5FE),
    onAccentContainer = Color(0xFF423A6A),
    divider = Color(0x241C1E29),
    track = Color(0xFFE4E7F5),
    neutralChip = Color(0xFFCFD3E5),
    onNeutralChip = Color(0xFF292B31),
    scrim = Color(0x66292B31),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Inter = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0, line: Double = 1.4) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, letterSpacing = spacing.em, lineHeight = (size * line).sp)

val EscarcelleTypography = Typography(
    displayLarge = style(56, FontWeight.Medium, -0.03, 1.0),
    displayMedium = style(42, FontWeight.Medium, -0.02, 1.1),
    headlineLarge = style(32, FontWeight.Medium, -0.015, 1.12),
    headlineMedium = style(25, FontWeight.Medium, -0.015, 1.12),
    headlineSmall = style(20, FontWeight.Medium, -0.015, 1.2),
    titleLarge = style(20, FontWeight.Medium),
    titleMedium = style(16, FontWeight.Medium),
    titleSmall = style(14, FontWeight.Medium),
    bodyLarge = style(15),
    bodyMedium = style(14),
    bodySmall = style(12),
    labelLarge = style(14, FontWeight.Medium),
    labelMedium = style(12),
    labelSmall = style(11, FontWeight.Medium, 0.08),
)

@Composable
fun EscarcelleTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = p.bg, primaryContainer = p.accentContainer,
            onPrimaryContainer = p.onAccentContainer, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerLow = p.bg,
            outline = p.divider, outlineVariant = p.divider, scrim = p.scrim,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = Color.White, primaryContainer = p.accentContainer,
            onPrimaryContainer = p.onAccentContainer, background = p.bg, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerLow = p.bg,
            outline = p.divider, outlineVariant = p.divider, scrim = p.scrim,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = EscarcelleTypography, content = content)
    }
}

object Space {
    val s1 = 2.8f
    val s2 = 5.6f
    val s3 = 8.4f
    val s4 = 11.2f
    val s6 = 16.8f
    val s8 = 22.4f
}

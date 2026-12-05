package io.github.tgoeury.escarcelle.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.prefs.ThemeMode

/**
 * Jetons d'un thème : système Nocturne (docs/design.md), sombre d'origine et clair dérivé, ou
 * charte homeOS « Cyberpunk-Neon » commune aux services de la maison (voir HomeosTokens).
 */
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
    /** Dépassements, erreurs, suppression. */
    val alert: Color,
    /** Repère du « jour » sur les jauges. */
    val marker: Color,
    /** Filet des cartes ; null : ombre portée à la place (thème clair). */
    val cardBorder: Color?,
    /** Liseré supérieur des cartes (homeOS). */
    val cardStripe: Color? = null,
    /** Grand montant de l'accueil. */
    val hero: Color = text,
    /** Habillage HUD homeOS : coins coupés, décor de fond, polices Rajdhani / Share Tech Mono. */
    val hud: Boolean = false,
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
    alert = Color(0xFFD2CEFD),
    marker = Color(0xFFE4E7F5),
    cardBorder = Color(0xFF3F424D),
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
    alert = Color(0xFF5D5294),
    marker = Color(0xFF3F424D),
    cardBorder = null,
)

/**
 * Jetons de la charte homeOS, en ARGB : copie des valeurs de homeos/homeos-tokens.css (posé par
 * le sync.py de SmartHome/[prod] homeos_theme). HomeosThemeTest compare chaque valeur au fichier
 * de la charte : après une mise à jour de la charte, le test dit quoi reporter ici.
 */
object HomeosTokens {
    const val BG0: Long = 0xFF060810
    const val BG1: Long = 0xFF0A0D15
    const val BG2: Long = 0xFF0E1220
    const val BG3: Long = 0xFF141828
    const val CYAN: Long = 0xFF00E5FF
    const val CYAN2: Long = 0xFF00B8CC
    const val CYAN_DIM: Long = 0x1F00E5FF
    const val YELLOW: Long = 0xFFFFE600
    const val RED: Long = 0xFFFF2A6D
    const val GREEN: Long = 0xFF39FF14
    const val ORANGE: Long = 0xFFFF6B35
    const val TEXT: Long = 0xFFC8E8EF
    const val TEXT_MID: Long = 0xADC8E8EF
    const val TEXT_DIM: Long = 0x73C8E8EF
    const val BORDER: Long = 0x1F00E5FF

    /** Coins coupés (--hos-cut-sm / -md / -lg) : boutons et champs, éléments moyens, cartes. */
    val CUT_SM = 6.dp
    val CUT_MD = 10.dp
    val CUT_LG = 14.dp

    /** Pas de la grille de fond (--hos-grid-size). */
    val GRID_SIZE = 48.dp
}

private fun hos(argb: Long) = Color(argb)

/** Thème homeOS : correspondances de theme-homeos.css du dashboard (ADR-046). */
val HomeosPalette = Palette(
    isDark = true,
    bg = hos(HomeosTokens.BG0),
    surface = hos(HomeosTokens.BG2),
    text = hos(HomeosTokens.TEXT),
    muted = hos(HomeosTokens.TEXT_MID),
    faint = hos(HomeosTokens.TEXT_DIM),
    accent = hos(HomeosTokens.CYAN),
    accentHigh = hos(HomeosTokens.YELLOW),
    accentContainer = hos(HomeosTokens.CYAN_DIM),
    onAccentContainer = hos(HomeosTokens.CYAN),
    divider = hos(HomeosTokens.BORDER),
    track = hos(HomeosTokens.CYAN).copy(alpha = 0.09f),
    neutralChip = hos(HomeosTokens.BG3),
    onNeutralChip = hos(HomeosTokens.TEXT),
    scrim = hos(HomeosTokens.BG0).copy(alpha = 0.8f),
    alert = hos(HomeosTokens.RED),
    marker = hos(HomeosTokens.YELLOW),
    cardBorder = hos(HomeosTokens.BORDER),
    cardStripe = hos(HomeosTokens.CYAN),
    hero = hos(HomeosTokens.CYAN),
    hud = true,
)

/**
 * Forme d'un élément : arrondi Nocturne de [radius], ou en homeOS coins coupés de [cut] en haut
 * à droite et en bas à gauche, comme les clip-path --hos-cut-* (0 dp : angles droits).
 */
fun Palette.shape(radius: Dp, cut: Dp = HomeosTokens.CUT_SM): Shape =
    if (hud) CutCornerShape(topStart = 0.dp, topEnd = cut, bottomEnd = 0.dp, bottomStart = cut) else RoundedCornerShape(radius)

/** Fond d'écran : couleur du thème, plus en homeOS la grille, les lueurs d'angle et les scanlines. */
fun Modifier.appBackground(p: Palette): Modifier =
    background(p.bg).then(if (p.hud) Modifier.drawBehind { homeosBackdrop() } else Modifier)

/** Décor de fond homeOS (--hos-corner-tl, --hos-corner-br, --hos-grid, --hos-scanlines). */
private fun DrawScope.homeosBackdrop() {
    val cyan = hos(HomeosTokens.CYAN)
    val tl = 300.dp.toPx()
    drawRect(
        Brush.radialGradient(listOf(cyan.copy(alpha = 0.08f), Color.Transparent), center = Offset.Zero, radius = tl * 0.7f),
        size = Size(tl, tl),
    )
    val br = 240.dp.toPx()
    drawRect(
        Brush.radialGradient(listOf(hos(HomeosTokens.YELLOW).copy(alpha = 0.05f), Color.Transparent),
            center = Offset(size.width, size.height), radius = br * 0.7f),
        topLeft = Offset(size.width - br, size.height - br), size = Size(br, br),
    )
    val line = 1.dp.toPx()
    val grid = cyan.copy(alpha = 0.025f)
    val step = HomeosTokens.GRID_SIZE.toPx()
    var x = 0f
    while (x < size.width) { drawRect(grid, Offset(x, 0f), Size(line, size.height)); x += step }
    var y = 0f
    while (y < size.height) { drawRect(grid, Offset(0f, y), Size(size.width, line)); y += step }
    val scan = Color.Black.copy(alpha = 0.14f)
    val period = 4.dp.toPx()
    y = period - line
    while (y < size.height) { drawRect(scan, Offset(0f, y), Size(size.width, line)); y += period }
}


val LocalPalette = staticCompositionLocalOf { DarkPalette }

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Inter = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0, line: Double = 1.4) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, letterSpacing = spacing.em, lineHeight = (size * line).sp)

/** Polices de la charte homeOS (TTF tirés de ses woff2 par tools/import_homeos_fonts.py). */
val Rajdhani = FontFamily(
    Font(R.font.homeos_rajdhani_400, FontWeight.Normal),
    Font(R.font.homeos_rajdhani_600, FontWeight.Medium),
    Font(R.font.homeos_rajdhani_600, FontWeight.SemiBold),
    Font(R.font.homeos_rajdhani_700, FontWeight.Bold),
)
val ShareTechMono = FontFamily(Font(R.font.homeos_share_tech_mono_400, FontWeight.Normal))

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

private fun hud(size: Int, weight: FontWeight, spacing: Double = 0.02, line: Double = 1.3, family: FontFamily = Rajdhani) =
    TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = weight, letterSpacing = spacing.em, lineHeight = (size * line).sp)

/**
 * Typographie homeOS : Rajdhani (titres, valeurs, texte courant, un peu plus grand que l'Inter
 * de Nocturne, son œil étant plus petit), Share Tech Mono pour les petits libellés en capitales.
 * Le grand montant porte le halo cyan de la charte (--hos-glow-cyan).
 */
val HomeosTypography = Typography(
    displayLarge = hud(58, FontWeight.Bold, 0.01, 1.0).copy(
        shadow = Shadow(hos(HomeosTokens.CYAN).copy(alpha = 0.45f), blurRadius = 24f),
    ),
    displayMedium = hud(44, FontWeight.Bold, 0.01, 1.1),
    headlineLarge = hud(32, FontWeight.Bold, 0.03, 1.12),
    headlineMedium = hud(26, FontWeight.SemiBold, 0.02, 1.12),
    headlineSmall = hud(21, FontWeight.SemiBold, 0.02, 1.2),
    titleLarge = hud(21, FontWeight.SemiBold),
    titleMedium = hud(17, FontWeight.SemiBold, 0.04),
    titleSmall = hud(15, FontWeight.SemiBold, 0.04),
    bodyLarge = hud(17, FontWeight.Normal),
    bodyMedium = hud(16, FontWeight.Normal),
    bodySmall = hud(14, FontWeight.Normal),
    labelLarge = hud(16, FontWeight.SemiBold, 0.08),
    labelMedium = hud(14, FontWeight.Normal),
    labelSmall = hud(11, FontWeight.Normal, 0.2, 1.4, ShareTechMono),
)

@Composable
fun EscarcelleTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val p = when (mode) {
        ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) DarkPalette else LightPalette
        ThemeMode.LIGHT -> LightPalette
        ThemeMode.DARK -> DarkPalette
        ThemeMode.HOMEOS -> HomeosPalette
    }
    val scheme = if (p.isDark) {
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
        MaterialTheme(colorScheme = scheme, typography = if (p.hud) HomeosTypography else EscarcelleTypography, content = content)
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

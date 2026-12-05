package io.github.tgoeury.escarcelle.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.core.Money
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import io.github.tgoeury.escarcelle.ui.theme.HomeosTokens
import io.github.tgoeury.escarcelle.ui.theme.PhosphorIcons
import io.github.tgoeury.escarcelle.ui.theme.ShareTechMono
import io.github.tgoeury.escarcelle.ui.theme.shape
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// ── Formats selon la langue de l'app ─────────────────────────────────────────────────────
@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** Formateur de montants dans la langue de l'app (« 1 234,50 € » / « €1,234.50 »). */
class MoneyFormat(private val language: String, private val currency: String) {
    fun format(cents: Long, showCents: Boolean = true) = Money.format(cents, language, currency, showCents)
    fun signed(cents: Long, incoming: Boolean) = (if (incoming) "+" else "−") + format(Math.abs(cents))
}

@Composable
fun rememberMoney(currency: String = "EUR"): MoneyFormat {
    val language = currentLocale().language
    return remember(language, currency) { MoneyFormat(language, currency) }
}

@Composable
fun rememberDayFormat(): (LocalDate) -> String {
    val locale = currentLocale()
    return remember(locale) {
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val f: (LocalDate) -> String = { it.format(formatter) }
        f
    }
}

// ── Icônes ───────────────────────────────────────────────────────────────────────────────
@Composable
fun PhIcon(name: String?, modifier: Modifier = Modifier, tint: Color = LocalPalette.current.text, size: Dp = 20.dp) {
    Icon(painterResource(PhosphorIcons.resolve(name)), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

@Composable
fun PhIcon(@DrawableRes res: Int, modifier: Modifier = Modifier, tint: Color = LocalPalette.current.text, size: Dp = 20.dp, description: String? = null) {
    Icon(painterResource(res), contentDescription = description, modifier = modifier.size(size), tint = tint)
}

/** Pastille carrée arrondie contenant l'icône d'une ligne de budget. */
@Composable
fun IconTile(name: String?, size: Dp = 36.dp, accent: Boolean = false) {
    val p = LocalPalette.current
    Box(
        Modifier.size(size).clip(p.shape(8.dp)).background(if (accent) p.accentContainer else p.surface),
        contentAlignment = Alignment.Center,
    ) {
        PhIcon(name, tint = if (accent) p.onAccentContainer else p.muted, size = size / 2)
    }
}

// ── Jauges ───────────────────────────────────────────────────────────────────────────────
@Composable
fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color = LocalPalette.current.accent,
    /** Position du « jour » dans la période (repère vertical), entre 0 et 1. */
    marker: Float? = null,
    /** Part des échéances à venir (ADR-044), dessinée en transparence à la suite du dépensé. */
    planned: Float = 0f,
    plannedColor: Color = color.copy(alpha = 0.35f),
) {
    val p = LocalPalette.current
    Box(modifier.fillMaxWidth().height(height + 8.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(p.shape(height / 2, 0.dp)).background(p.track)
                .drawBehind {
                    val filled = fraction.coerceIn(0f, 1f)
                    val w = size.width * filled
                    val ahead = size.width * planned.coerceIn(0f, 1f - filled)
                    if (ahead > 0f) drawRect(plannedColor, topLeft = Offset(w, 0f), size = size.copy(width = ahead))
                    drawRect(color, size = size.copy(width = w))
                },
        )
        if (marker != null) {
            Box(
                Modifier.fillMaxWidth().height(height + 8.dp).drawBehind {
                    val x = size.width * marker.coerceIn(0f, 1f)
                    drawLine(p.marker, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                },
            )
        }
    }
}

// ── Sélecteur segmenté (« seg » du design) ───────────────────────────────────────────────
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.clip(p.shape(8.dp)).border(1.dp, p.divider, p.shape(8.dp))) {
        options.forEachIndexed { index, (value, label) ->
            val on = value == selected
            if (index > 0) Box(Modifier.size(1.dp, 34.dp).background(p.divider))
            Box(
                Modifier.clickable { onSelect(value) }
                    .then(if (on) Modifier.border(1.dp, p.accent, if (p.hud) RectangleShape else RoundedCornerShape(if (index == 0) 8.dp else 0.dp)) else Modifier)
                    .heightIn(min = 34.dp).padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) p.accent else p.text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), maxLines = 1)
            }
        }
    }
}

// ── Boutons ──────────────────────────────────────────────────────────────────────────────
@Composable
fun AccentButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null, minHeight: Dp = 48.dp) {
    val p = LocalPalette.current
    val color = if (enabled) p.accent else p.accent.copy(alpha = 0.45f)
    Row(
        modifier.heightIn(min = minHeight).clip(p.shape(8.dp)).border(1.dp, color, p.shape(8.dp))
            .then(if (p.hud) Modifier.background(color) else Modifier)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val content = if (p.hud) p.bg else color
        if (icon != null) PhIcon(icon, tint = content, size = 18.dp, modifier = Modifier.padding(end = 6.dp))
        Text(text, color = content, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp))
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, color: Color = LocalPalette.current.text) {
    val p = LocalPalette.current
    Row(
        modifier.heightIn(min = 44.dp).clip(p.shape(8.dp)).border(1.dp, p.divider, p.shape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) PhIcon(icon, tint = color, size = 18.dp, modifier = Modifier.padding(end = 8.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val p = LocalPalette.current
    Row(
        modifier.clip(p.shape(8.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) PhIcon(icon, tint = p.accent, size = 16.dp, modifier = Modifier.padding(end = 6.dp))
        Text(text, color = p.accent, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp))
    }
}

// ── Surfaces ─────────────────────────────────────────────────────────────────────────────
@Composable
fun NCard(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val shape = p.shape(8.dp, HomeosTokens.CUT_LG)
    val stripe = p.cardStripe
    Column(
        modifier
            .then(p.cardBorder?.let { Modifier.border(BorderStroke(1.dp, it), shape) } ?: Modifier.shadow(2.dp, shape))
            .clip(shape).background(p.surface)
            .then(if (stripe != null) Modifier.drawBehind { drawRect(stripe, size = Size(size.width, 2.dp.toPx())) } else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** Filet qui s'estompe aux deux extrémités : signature Nocturne. */
@Composable
fun FadingRule(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(
        modifier.fillMaxWidth().height(1.dp).background(
            Brush.horizontalGradient(0f to Color.Transparent, 0.12f to p.divider, 0.88f to p.divider, 1f to Color.Transparent),
        ),
    )
}

@Composable
fun Avatar(initial: String, background: Color, foreground: Color, size: Dp = 34.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Text(initial.take(1).uppercase(), color = foreground, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp))
    }
}

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.accent) {
    Text(text.uppercase(), modifier = modifier, color = color, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.1.sp * 10))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable RowScope.() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = LocalPalette.current.text)
        if (action != null) Row(content = action)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 13, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier = modifier, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyMedium.copy(fontSize = size.sp), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Puce de choix (lignes de budget, comptes…). */
@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, icon: String? = null) {
    val p = LocalPalette.current
    Row(
        Modifier.clip(p.shape(8.dp)).background(if (selected) p.accentContainer else Color.Transparent)
            .border(1.dp, if (selected) p.accent else p.divider, p.shape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) PhIcon(icon, tint = if (selected) p.onAccentContainer else p.muted, size = 16.dp, modifier = Modifier.padding(end = 6.dp))
        Text(label, color = if (selected) p.onAccentContainer else p.text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), maxLines = 1)
    }
}

/** Interrupteur au style du design (piste + pastille). */
@Composable
fun ToggleRow(label: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = p.text)
            if (sub != null) Muted(sub, size = 12)
        }
        Box(
            Modifier.size(44.dp, 26.dp).clip(p.shape(13.dp, 5.dp)).background(if (checked) p.accentContainer else Color.Transparent)
                .border(1.dp, if (checked) p.accent else p.track, p.shape(13.dp, 5.dp)).padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(20.dp).clip(if (p.hud) p.shape(0.dp, 4.dp) else CircleShape).background(if (checked) p.accentHigh else p.muted))
        }
    }
}

@Composable
fun AmountLabel(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.text, size: Int = 14, weight: FontWeight = FontWeight.Normal) {
    val base = MaterialTheme.typography.bodyMedium
    // homeOS : montants en Share Tech Mono, chasse fixe (une seule graisse).
    val family = if (LocalPalette.current.hud) ShareTechMono else base.fontFamily
    Text(text, modifier = modifier, color = color, style = base.copy(fontFamily = family, fontSize = size.sp, fontWeight = weight, fontFeatureSettings = "tnum"))
}

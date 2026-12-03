package io.github.tgoeury.escarcelle.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tgoeury.escarcelle.R
import io.github.tgoeury.escarcelle.data.model.Item
import io.github.tgoeury.escarcelle.data.model.OperationData
import io.github.tgoeury.escarcelle.ui.Lookups
import io.github.tgoeury.escarcelle.ui.theme.LocalPalette
import java.time.LocalDate
import java.time.format.TextStyle

/** Libellé principal d'une opération : origine, sinon note, sinon ligne. */
@Composable
fun operationTitle(op: OperationData, lookups: Lookups): String =
    op.origin ?: op.note ?: op.allocations.firstOrNull()?.let { lookups.line(it.budgetLineId)?.data?.name }
        ?: stringResource(kindLabel(op))

fun kindLabel(op: OperationData): Int = when (op.kind) {
    "expense" -> R.string.kind_expense
    "refund" -> R.string.kind_refund
    "income" -> R.string.kind_income
    else -> if (op.direction == "in") R.string.transfer_in else R.string.transfer_out
}

fun operationIcon(op: OperationData, lookups: Lookups): String? = when (op.kind) {
    "transfer" -> "ph-arrows-left-right"
    "income" -> op.allocations.firstOrNull()?.let { lookups.line(it.budgetLineId)?.data?.icon } ?: "ph-arrow-down-left"
    else -> op.allocations.firstOrNull()?.let { lookups.line(it.budgetLineId)?.data?.icon }
}

@Composable
fun OperationRow(item: Item<OperationData>, lookups: Lookups, onClick: () -> Unit, showDate: Boolean = false) {
    val p = LocalPalette.current
    val op = item.data
    val money = rememberMoney(lookups.household.currency)
    val day = rememberDayFormat()
    val incoming = op.direction == "in"
    val lineNames = op.allocations.mapNotNull { lookups.line(it.budgetLineId)?.data?.name }
    val meta = buildList {
        if (showDate) add(day(LocalDate.parse(op.date)))
        add(if (lineNames.isEmpty()) stringResource(kindLabel(op)) else lineNames.joinToString(" + "))
        op.paidBy?.let { add(lookups.personName(it)) }
        if (op.kind != "transfer") add(stringResource(if (op.shared) R.string.shared_lower else R.string.personal_lower))
    }.joinToString(" · ")
    val (bg, fg) = lookups.personColors(op.paidBy, p)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(p.surface), contentAlignment = Alignment.Center) {
                PhIcon(operationIcon(op, lookups), tint = p.muted, size = 17.dp)
            }
            if (op.paidBy != null) {
                Box(Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(18.dp).clip(CircleShape).background(p.bg).padding(2.dp)) {
                    Avatar(lookups.personName(op.paidBy), bg, fg, size = 14.dp)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(operationTitle(op, lookups), style = MaterialTheme.typography.bodyMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted(meta, size = 12, maxLines = 1)
            if (item.syncError != null) {
                Text(stringResource(R.string.sync_rejected, item.syncError), color = p.accentHigh, fontSize = 11.sp, maxLines = 2)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountLabel(money.signed(op.amount, incoming), color = if (incoming) p.accentHigh else p.text)
            if (item.pending) PhIcon(R.drawable.ph_cloud_arrow_up, tint = p.faint, size = 12.dp)
        }
    }
}

/** « Aujourd'hui », « Hier » ou « mar. 22 nov. ». */
@Composable
fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    val locale = currentLocale()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.SHORT, locale)}" +
            if (day.year != today.year) " ${day.year}" else ""
    }
}

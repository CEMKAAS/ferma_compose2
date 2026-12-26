package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import com.zaroslikov.fermacompose2.supportFun.toDrawRes

internal fun headLabel(count: Long) = "$count " + count.plural("голова", "головы", "голов")

internal fun servingCount(remaining: Double, quantity: Double): String {
    if (quantity <= 0 || !quantity.isFinite()) return "—"
    return (remaining.toBigDecimal() + 1e-10.toBigDecimal()).divideToIntegralValue(quantity.toBigDecimal())
        .coerceAtMost(Long.MAX_VALUE.toBigDecimal()).toLong().servingLabel()
}

@Composable
internal fun PortionValue(label: String, value: String, modifier: Modifier, edit: (() -> Unit)? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(FeedFieldBg, FeedShape)
            .then(if (edit != null) Modifier.clickable(onClick = edit) else Modifier)
            .padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (edit != null) Icon(Icons.Outlined.Edit, "Изменить режим выдачи", Modifier.size(17.dp), tint = FeedGreen)
        }
    }
}

@Composable
internal fun ManualServingSummary(
    total: String, remaining: String, stock: String, single: Boolean, perHead: String? = null
) {
    val title = if (single) "За одну выдачу" else "Одна порция"
    PortionSummary(FeedKind.Own, title, total, perHead.orEmpty(), wheat = true) {
        FeedPair("В партии", remaining)
        FeedPair("Запас", stock)
    }
}

@Composable
internal fun PortionSummary(
    kind: FeedKind, title: String, value: String, note: String,
    wheat: Boolean = kind == FeedKind.Mix, details: @Composable () -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().background(kind.surface, FeedShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SummaryIcon(kind, wheat)
            Column(Modifier.weight(1f)) {
                Text(title, color = kind.tint, style = MaterialTheme.typography.labelMedium)
                Text(value, style = MaterialTheme.typography.titleLarge, fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold)
            }
        }
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
        details()
    }
}

@Composable
private fun SummaryIcon(kind: FeedKind, wheat: Boolean, iconRes: Int? = null) {
    Box(Modifier.size(36.dp).background(Color.White, FeedShape), contentAlignment = Alignment.Center) {
        if (iconRes != null) Icon(painterResource(iconRes), null, Modifier.size(20.dp), tint = kind.tint)
        else if (wheat) WheatIcon(kind.tint)
        else Icon(kind.icon, null, Modifier.size(19.dp), tint = kind.tint)
    }
}

@Composable
internal fun FeedBatchSummary(
    kind: FeedKind, title: String, detail: String, amount: String = "", iconRes: Int? = null,
    smallDetail: Boolean = false, unitPrice: String? = null,
    onEdit: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {}
) {
    val stackPrice = LocalDensity.current.fontScale >= 1.5f
    @Composable
    fun Price() {
        Text(amount, color = kind.tint, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        if (unitPrice != null) Text(unitPrice, color = kind.tint,
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
    }
    Column(Modifier.fillMaxWidth().background(kind.surface, FeedShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryIcon(kind, wheat = true, iconRes = iconRes)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(detail, color = kind.tint,
                    style = if (smallDetail) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge)
                if (stackPrice && amount.isNotEmpty()) Price()
            }
            if (!stackPrice && amount.isNotEmpty()) {
                Column(Modifier.widthIn(max = 112.dp), horizontalAlignment = Alignment.End) { Price() }
            }
            if (onEdit != null) IconButton(onClick = onEdit,
                modifier = Modifier.align(Alignment.Top).offset(x = 12.dp, y = (-12).dp)) {
                Icon(Icons.Outlined.Edit, "Изменить состав", Modifier.size(20.dp), tint = kind.tint)
            }
        }
        content()
    }
}

@Composable
internal fun EditableHeading(title: String, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Heading(title) }
        FeedLink("Изменить", onEdit)
    }
}

@Composable
private fun FeedKey.debitLabel(rows: List<FeedIngredient>, batchUnit: Suffix): String {
    val source = "−${rows.sumOf { it.input.amount }.pretty()} ${suffix.unitText()}"
    if (batchUnit != Suffix.KILOGRAM || suffix == batchUnit) return source
    return "$source → ${rows.sumOf { it.quantity }.pretty()} ${batchUnit.unitText()}"
}

@Composable
private fun ReviewIngredients(batch: FeedBatch, supply: String?, creating: Boolean, edit: () -> Unit) {
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    val parts = batch.ingredients.groupBy { it.input.key }
    val product = parts.keys.singleOrNull()
    val quantity = "${batch.remaining.pretty()} $unit"
    val amount = if (batch.remainingCost > 0) "${batch.remainingCost.cash()} $currency" else ""
    if (!creating && product != null) {
        PortionSummary(product.kind(), batch.name,
            quantity + if (amount.isNotEmpty()) "  ·  $amount" else "", product.title)
        return
    }
    val cardKind = product?.kind() ?: FeedKind.Mix
    val price = if (product == null && batch.remaining > 0 && amount.isNotEmpty())
        "${(batch.remainingCost / batch.remaining).cash()} $currency/$unit" else null
    val detail = if (creating) supply else price
    FeedBatchSummary(cardKind, batch.name, if (detail != null) "$quantity  ·  $detail" else quantity,
        amount = amount, smallDetail = !creating, unitPrice = if (creating) price else null,
        onEdit = if (product != null) edit else null) {
        if (product == null) {
            if (parts.isNotEmpty()) FeedCompositionBar(parts.values.map { rows -> rows.sumOf { it.quantity } })
        } else if (product.title != batch.name || product.suffix != batch.suffix) {
            FeedPair(product.title, product.debitLabel(batch.ingredients, batch.suffix))
        }
    }
    if (!creating) return
    if (product != null) {
        FeedNote("Продукт останется в резерве до закрытия партии.")
        return
    }
    EditableHeading("В резерв на складе", edit)
    parts.entries.forEachIndexed { index, (key, rows) ->
        val price = rows.sumOf { it.cost }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(26.dp).background(ingredientColor(index), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(key.origin.toDrawRes()), key.source(), Modifier.size(17.dp), tint = Color.White)
            }
            Text(key.receiptTitle(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            val debit = key.debitLabel(rows, batch.suffix)
            val cost = if (price > 0) "${price.cash()} $currency" else ""
            val separateCost = cost.isNotEmpty() && key.suffix != batch.suffix
            Column(Modifier.weight(1.2f), horizontalAlignment = Alignment.End) {
                FeedAmountText(if (cost.isEmpty() || separateCost) debit else "$debit  ·  $cost",
                    color = LocalContentColor.current,
                    style = MaterialTheme.typography.labelLarge.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold))
                if (separateCost) Text(cost, textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelMedium, color = FeedMuted)
            }
        }
    }
    HorizontalDivider(color = FeedLine)
}

@Composable
internal fun PortionReview(
    batch: FeedBatch, creating: Boolean, selected: List<FeedAnimal>,
    amounts: Map<Long, Double>, charges: Map<Long, Double>, sum: Double, schedule: FeedScheduleDraft?,
    editRecipe: () -> Unit, editRecipients: () -> Unit, editSchedule: () -> Unit
) {
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    val supply = when {
        !creating || selected.isEmpty() -> null
        schedule == null -> servingCount(batch.remaining, sum)
        else -> rememberFeedForecast(schedule, sum, batch.remaining)?.feedingDays?.let { days ->
            days.feedingDaysLabel() + if (schedule.byWeekday || schedule.interval != "1") " кормления" else ""
        }
    }
    ReviewIngredients(batch, supply, creating, editRecipe)
    val single = selected.singleOrNull()
    EditableHeading("Кому и сколько", editRecipients)
    if (selected.isEmpty()) Text("Без получателей")
    if (single != null) FeedRecipientRow(single)
    else selected.forEach { animal ->
        val cost = charges[animal.id]?.takeIf { batch.remainingCost > 0 }?.let { "${it.cash()} $currency" }
        ServingRecipient(animal, amounts.getValue(animal.id), sum, unit, cost, single = false)
    }
    if (selected.isNotEmpty()) {
        val different = schedule?.otherAmounts != null
        val times = schedule?.slotsFor(sum)?.sortedBy { it.time }?.joinToString {
            if (different) "${it.time} — ${it.quantity.pretty()} $unit" else it.time
        }
        FeedRow(FeedKind.Time, schedule?.summary ?: "Вручную", times ?: "По кнопке «Покормить»",
            if (different) "" else "${sum.pretty()} $unit", if (different) "" else "за раз", onClick = editSchedule)
        if (schedule != null && batch.plan?.paused == true) FeedNote("Расписание останется на паузе.")
        if (!creating && single != null && schedule == null) FeedPair("Запас корма", servingCount(batch.remaining, sum))
    }
    if (creating) FeedNote(if (batch.ingredients.all { it.input.key.origin == ProductOrigin.ADD })
        "При создании партии сырьё спишется один раз. При выдаче учтётся только количество корма."
        else "При создании партии сырьё спишется один раз. Расходы животных обновятся при выдаче корма.")
}

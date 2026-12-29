package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedStock
import com.zaroslikov.fermacompose2.R

@Composable
internal fun ProductTile(kind: FeedKind, size: Dp = 34.dp) {
    Box(Modifier.size(size).background(kind.surface, RoundedCornerShape(11.dp)), Alignment.Center) {
        if (kind == FeedKind.Own) {
            Icon(painterResource(R.drawable.icon_add_product), null, Modifier.size(20.dp), tint = kind.tint)
        } else {
            Icon(kind.icon, null, Modifier.size(19.dp), tint = kind.tint)
        }
    }
}

@Composable
internal fun MixIngredientCard(
    input: FeedInput, stock: FeedStock?, cost: Double?, currency: String, stockLabel: String,
    field: String, percent: Boolean, weight: String, onWeightChange: (String) -> Unit, change: (String) -> Unit
) {
    val key = input.key
    val unit = key.suffix.unitText()
    val needsWeight = FeedMath.kg(key.suffix) == null
    val missingWeight = needsWeight && weight.number() == 0.0
    val available = stock?.available ?: 0.0
    val shortage = input.amount - available
    val short = !(percent && missingWeight) && shortage > 1e-10
    val canRestore = !percent && input.amount > 0 && !short
    var previous by remember { mutableStateOf(field.takeIf { canRestore }) }
    val restore = previous?.takeIf { !percent && short && it.number() <= available }
    val suffix = if (percent) "%" else unit
    val amountField: @Composable () -> Unit = {
        FeedInputBox(field, "Значение, $suffix", Modifier.onFocusChanged {
            if (canRestore) previous = field
        }, suffix, numeric = true, error = short, inline = true) { new ->
            if (previous == null && canRestore) previous = field
            change(new)
        }
        if (restore != null) FeedLink("Вернуть ${restore.number().pretty()} $unit") { change(restore) }
    }
    FeedCard(padding = 12.dp, gap = 6.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProductTile(key.kind())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(key.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                Text(stockLabel, color = FeedMuted, style = MaterialTheme.typography.bodySmall)
                val summary = when {
                    short -> "Не хватает ${shortage.pretty()} $unit"
                    input.amount <= 0 || (percent && missingWeight) -> null
                    cost != null -> "${input.amount.pretty()} $unit  ·  ${cost.cash()} $currency"
                    !needsWeight || percent -> "В смесь ${input.amount.pretty()} $unit"
                    else -> null
                }
                if (summary != null) Text(summary, color = if (short) FeedKind.Error.tint else FeedGreen,
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
            if (needsWeight) {
                val kg = (input.amount * weight.number()).takeIf { it.isFinite() && it > 0 }
                Text("${kg?.pretty() ?: "—"} кг", Modifier.widthIn(max = 125.dp),
                    color = if (kg == null) FeedMuted else FeedGreen,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            } else {
                Column(Modifier.weight(.85f),
                    horizontalAlignment = Alignment.CenterHorizontally) { amountField() }
            }
        }
        if (needsWeight) {
            val massLabel = "Масса 1 $unit"
            Row(Modifier.fillMaxWidth().padding(horizontal = if (percent) 0.dp else 2.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val amountColumn: @Composable () -> Unit = {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        IngredientLabel(if (percent) "Доля" else "Количество")
                        amountField()
                    }
                }
                if (!percent) amountColumn()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    IngredientLabel(massLabel, missingWeight)
                    FeedInputBox(weight, massLabel, Modifier, "кг", numeric = true,
                        inline = true, required = missingWeight, onChange = onWeightChange)
                }
                if (percent) amountColumn()
            }
        }
    }
}

@Composable
internal fun IngredientLabel(label: String, required: Boolean = false) {
    Text(buildAnnotatedString {
        append(label)
        if (required) withStyle(SpanStyle(color = FeedOrange)) { append(" *") }
    }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, fontSize = 13.sp)
}

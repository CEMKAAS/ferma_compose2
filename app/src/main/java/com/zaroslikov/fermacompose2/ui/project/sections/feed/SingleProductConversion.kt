package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.repository.FeedInput

@Composable
internal fun SingleProductConversion(
    input: FeedInput, available: Double?, stockLabel: String, quantityKg: Double?,
    amount: String, weight: String, onAmountChange: (String) -> Unit, onWeightChange: (String) -> Unit,
    onRename: (() -> Unit)?, editing: Boolean, nameField: @Composable () -> Unit
) {
    val unit = input.key.suffix.unitText()
    val mass = input.kgPerUnit?.takeIf { it > 0.0 }
    val missing = mass == null
    val short = input.amount > (available ?: 0.0) + 1e-10
    FeedCard(padding = 14.dp, gap = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            ProductTile(input.key.kind(), size = 38.dp)
            val rename = if (onRename == null) Modifier else
                Modifier.clickable(onClickLabel = "Переименовать корм", onClick = onRename)
            Column(Modifier.weight(1f).heightIn(min = 48.dp).then(rename),
                verticalArrangement = Arrangement.Center) {
                Heading(input.key.title)
                Text(stockLabel, color = FeedMuted, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp)
            }
        }
        nameField()
        HorizontalDivider(color = FeedLine)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            IngredientLabel("Количество на корм")
            FeedInputBox(amount, "Количество на корм", Modifier, unit, numeric = true,
                inline = true, error = short, onChange = onAmountChange)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val label = "Масса 1 $unit"
            IngredientLabel(label, required = missing)
            FeedInputBox(weight, label, Modifier, "кг", numeric = true, inline = true,
                required = missing, onChange = onWeightChange)
            Text(if (missing) "Укажите массу в килограммах." else if (editing) "Для пересчёта всего остатка." else "Для пересчёта всего остатка и порции.",
                color = if (missing) FeedOrange else FeedMuted, style = MaterialTheme.typography.bodySmall)
        }
    }

    val total = quantityKg?.let { "${it.pretty()} кг" } ?: "— кг"
    val tint = if (quantityKg == null) FeedMuted else FeedGreen
    Column(Modifier.fillMaxWidth().background(if (quantityKg == null) FeedFieldBg else FeedKind.Own.surface,
        FeedShape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Heading("На корм")
            Text(total, Modifier.weight(1f), color = tint, style = MaterialTheme.typography.titleLarge,
                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
        }
        val formula = when {
            mass == null -> "Вес появится после ввода массы."
            input.amount <= 0.0 -> "Укажите количество на корм."
            quantityKg == null -> "Проверьте количество и остаток."
            else -> "${input.amount.pretty()} $unit × ${mass.pretty()} кг = $total"
        }
        Text(formula, color = tint, style = MaterialTheme.typography.bodySmall,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
    val stockKg = if (available != null && mass != null) available * mass else null
    val remaining = if (stockKg != null && quantityKg != null) (stockKg - quantityKg).coerceAtLeast(0.0) else null
    FeedCard(padding = 14.dp, gap = 12.dp) {
        FeedPair("Доступно", stockKg?.let { "${it.pretty()} кг" } ?: "— кг")
        FeedPair("На корм", if (quantityKg == null) "— кг" else "−$total")
        HorizontalDivider(color = FeedLine)
        FeedPair("Останется", remaining?.let { "${it.pretty()} кг" } ?: "— кг",
            if (remaining == null) FeedMuted else FeedGreen)
    }
    if (missing) FeedNote("Без массы в кг продолжить нельзя.", FeedKind.Mix)
    else if (!editing) Text("Порции для животных будут указаны в кг.", color = FeedMuted,
        style = MaterialTheme.typography.bodySmall, fontSize = 13.sp)
}

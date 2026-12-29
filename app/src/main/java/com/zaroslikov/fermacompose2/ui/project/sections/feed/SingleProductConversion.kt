package com.zaroslikov.fermacompose2.ui.project.sections.feed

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
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedRecipe

private fun Double.summaryValue(): String {
    val rounded = pretty()
    return if (this > 0.0 && rounded == "0") exact().replace('.', ',') else rounded
}

@Composable
internal fun SingleProductMass(unit: String, weight: String, missing: Boolean, onChange: (String) -> Unit) {
    val label = "Масса 1 $unit"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        IngredientLabel(label, required = missing)
        FeedInputBox(weight, label, Modifier, "кг", numeric = true, required = missing, onChange = onChange)
        if (missing) Text("Укажите массу в килограммах.", color = FeedOrange, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SingleSummaryRow(label: String, value: String, pending: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { Heading(label) }
        Text(value, Modifier.widthIn(max = 144.dp), color = if (pending) FeedMuted else FeedGreen,
            style = MaterialTheme.typography.titleLarge, fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
    }
}

@Composable
internal fun SingleProductSummary(
    input: FeedInput, recipe: FeedRecipe?, currency: String, convert: Boolean, editing: Boolean
) {
    val purchase = recipe?.takeIf { it.cost > 0.0 && input.key.origin == ProductOrigin.EXPENSES }
    if (!convert && purchase == null) return
    val mass = input.kgPerUnit?.takeIf { it > 0.0 }
    val missing = convert && mass == null
    val feedUnit = recipe?.suffix?.unitText() ?: "кг"
    val total = "${recipe?.quantity?.summaryValue() ?: "—"} $feedUnit"
    RecipePanel {
        if (convert) {
            SingleSummaryRow("На корм", total, pending = recipe == null)
            val formula = when {
                mass == null -> "Вес появится после ввода массы."
                input.amount <= 0.0 -> "Укажите количество на корм."
                recipe != null ->
                    "${input.amount.summaryValue()} ${input.key.suffix.unitText()} × ${mass.summaryValue()} кг = $total"
                else -> null
            }
            if (formula != null) Text(formula, color = FeedMuted, style = MaterialTheme.typography.bodySmall)
        }
        if (purchase != null) {
            if (convert) HorizontalDivider(color = FeedLine)
            SingleSummaryRow("Стоимость корма", "${purchase.cost.cash()} $currency")
            val rate = purchase.cost / purchase.quantity
            val roundedRate = FeedMath.proportion(purchase.cost, 1.0, purchase.quantity)
            val price = if ((roundedRate * purchase.quantity).cash() == purchase.cost.cash()) roundedRate.cash()
                else "≈${rate.summaryValue()}"
            Text("$total × $price $currency/$feedUnit", color = FeedMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (missing) FeedNote("Без массы в кг продолжить нельзя.", FeedKind.Mix)
    else if (convert && !editing) FeedNote("Порции для животных будут указаны в кг.", FeedKind.Own)
}

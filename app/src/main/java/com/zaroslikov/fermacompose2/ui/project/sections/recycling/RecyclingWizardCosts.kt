package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.black_2
import com.zaroslikov.fermacompose2.ghostly_white
import com.zaroslikov.fermacompose2.grey_2
import com.zaroslikov.fermacompose2.marengo
import com.zaroslikov.fermacompose2.red_1
import com.zaroslikov.fermacompose2.red_3
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun WizardCosts(
    draft: WizardDraft,
    stock: List<ProcessingStock>,
    currency: Suffix,
    update: (WizardDraft) -> Unit
) {
    val ingredients = draft.ingredients(stock, currency)
    val rawKeys = draft.raw.keys.toList()
    val available = stock.associateBy { it.key }
    val money = currency.processingSymbol()
    val rawCost = ingredients.rawCost()
    if (ingredients.size == 1 && draft.outputs.all { it.quantity == null }) {
        WizardHeading("Стоимость сырья")
    } else if (processingCompact()) {
        Column(Modifier.fillMaxWidth()) {
            WizardHeading("Сырьё на партию")
            Text(rawCost?.let { "${it.moneyText()} $money" } ?: "—", fontSize = 16.sp,
                fontWeight = FontWeight.Bold, color = black_2)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Сырьё на партию", Modifier.weight(1f).semantics { heading() }, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, color = black_2)
            Text(rawCost?.let { "${it.moneyText()} $money" } ?: "—", fontSize = 16.sp,
                fontWeight = FontWeight.Bold, color = black_2)
        }
    }
    ProcessingCard(Modifier.fillMaxWidth()) {
        ingredients.forEachIndexed { index, item ->
            if (index > 0) CostDivider()
            val rawKey = rawKeys[index]
            val unit = item.countSuffix.processingSymbol()
            val quantity = item.count.processingNumber()
            val basis = if (item.productOrigin == ProductOrigin.ADD) "Себестоимость" else "Покупка"
            val estimate = draft.estimates[rawKey] ?: RawEstimate()
            val editable = available.getValue(rawKey).priceFor(item.count) == null
            key(rawKey) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                CostLine(
                    item.title, item.productOrigin ?: ProductOrigin.ADD,
                    if (item.price == null) "$quantity $unit"
                    else "$basis · $quantity $unit × ${item.price?.moneyText()} $money/$unit",
                    item.priceAll?.let { "${it.moneyText()} $money" } ?: "—", editable,
                    if (editable) Modifier.clickable { expanded = !expanded } else Modifier
                )
                if (expanded && editable) {
                    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        ProcessingPriceEditor(item.count, item.countSuffix, currency, estimate.price, estimate.total) { price, total ->
                            update(draft.copy(estimates = draft.estimates + (rawKey to RawEstimate(price, total))))
                        }
                    }
                }
            }
        }
    }
    WizardHeading("Стоимость продукции")
    draft.outputs.forEach { output ->
        key(output.key) {
            val qty = output.quantity
            var expanded by rememberSaveable { mutableStateOf(qty != null && output.price.isBlank()) }
            ProcessingCard(Modifier.fillMaxWidth()) {
                val unit = output.unit.processingSymbol()
                val quantity = qty?.let { "${it.processingNumber()} $unit" } ?: "—"
                CostLine(
                    output.title, ProductOrigin.ADD,
                    when {
                        qty == null || expanded -> ""
                        output.price.isBlank() -> quantity
                        else -> "$quantity × ${output.price} $money/$unit"
                    },
                    if (expanded) quantity else output.amount?.let { "${it.moneyText()} $money" } ?: "—",
                    editable = qty != null && !expanded,
                    modifier = if (qty != null) Modifier.clickable { expanded = !expanded } else Modifier
                )
                if (qty != null && expanded) {
                    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        ProcessingPriceEditor(qty, output.unit, currency, output.price, output.total) { price, total ->
                            update(draft.copy(outputs = draft.outputs.map {
                                if (it.key == output.key) output.copy(price = price, total = total) else it
                            }))
                        }
                    }
                }
            }
        }
    }
    WizardTotal(draft, rawCost, currency)
    val unknown = draft.outputs.filter { it.quantity == null }
    if (unknown.isNotEmpty()) ProcessingHint(
        if (unknown.size == 1) "Укажите фактический выход при приёмке продукта «${unknown.single().title.trim()}»."
        else "Укажите фактический выход при приёмке продукции."
    )
}

@Composable
private fun CostDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = grey_2)
}

@Composable
private fun CostLine(
    title: String, origin: ProductOrigin, detail: String, value: String, editable: Boolean = false,
    modifier: Modifier = Modifier
) {
    val compact = processingCompact()
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ProcessingIcon(origin)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = black_2)
            if (detail.isNotEmpty()) Text(detail, fontSize = 12.sp, lineHeight = 16.sp, color = marengo)
            if (compact) Text(value, fontSize = 14.sp, color = black_2, fontWeight = FontWeight.Bold)
        }
        if (!compact) Text(value, fontSize = 14.sp, color = black_2, fontWeight = FontWeight.Bold)
        if (editable) Icon(Icons.Outlined.Edit, "Изменить стоимость · $title", Modifier.size(16.dp), tint = ProcessingGreen)
    }
}

@Composable
private fun WizardTotal(
    draft: WizardDraft, rawCost: Double?, currency: Suffix, onEdit: (() -> Unit)? = null
) {
    ProcessingTotal(knownOutputTotal(draft.outputs.map { it.amount }), rawCost, currency,
        if (draft.outputs.all { it.quantity == null }) "—" else "Не указана", onEdit)
}

@Composable
internal fun ProcessingTotal(
    total: Double?, rawCost: Double?, currency: Suffix, unknown: String = "Не указана", onEdit: (() -> Unit)? = null
) {
    val difference = if (rawCost != null && total != null) rawCost - total else null
    val loss = difference != null && difference > 0.005
    val color = if (loss) red_1 else ProcessingGreen
    val money = currency.processingSymbol()
    val compact = processingCompact()
    val value = total?.let { "${it.moneyText()} $money" } ?: unknown
    Row(Modifier.fillMaxWidth().background(if (loss) red_3 else ProcessingMint, RoundedCornerShape(14.dp))
        .then(if (onEdit == null) Modifier else Modifier.clickable(onClick = onEdit))
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Общая стоимость", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
            if (compact) Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (difference != null && loss) Text("На ${difference.moneyText()} $money ниже затрат", fontSize = 12.sp, color = color)
        }
        if (!compact) Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (onEdit != null) Icon(Icons.Outlined.Edit, "Изменить стоимость", Modifier.size(18.dp), tint = color)
    }
}

private val reviewDate = DateTimeFormatter.ofPattern("d MMMM yyyy 'г. в' HH:mm", Locale.forLanguageTag("ru"))

@Composable
internal fun WizardReview(
    draft: WizardDraft,
    stock: List<ProcessingStock>,
    currency: Suffix,
    update: (WizardDraft) -> Unit,
    goTo: (Int) -> Unit
) {
    WizardHeading("Начало переработки")
    Row(Modifier.fillMaxWidth().background(ghostly_white, RoundedCornerShape(12.dp)).clickable { goTo(2) }
        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Дата и время", fontSize = 12.sp, color = marengo)
            Text(draft.start.format(reviewDate), color = black_2, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
        Icon(Icons.Outlined.DateRange, "Изменить начало", Modifier.size(20.dp), tint = marengo)
    }
    WizardHeading("Спишется со склада") { goTo(1) }
    val ingredients = draft.ingredients(stock, currency)
    ProcessingCard(Modifier.fillMaxWidth()) {
        ingredients.forEachIndexed { index, item ->
            if (index > 0) CostDivider()
            CostLine(item.title, item.productOrigin ?: ProductOrigin.ADD, "", item.rawLabel())
        }
    }
    WizardHeading(if (draft.outputs.any { it.delayed }) "Планируемый выход" else "Поступит на склад") { goTo(3) }
    val money = currency.processingSymbol()
    ProcessingCard(Modifier.fillMaxWidth()) {
        draft.outputs.forEachIndexed { index, output ->
            if (index > 0) CostDivider()
            val ready = output.ready(draft.start)
            val unit = output.unit.processingSymbol()
            val quantity = output.quantity?.let { "${it.processingNumber()} $unit" } ?: "—"
            val amount = output.amount
            val detail = when {
                ready != null -> ready.shortMoment()
                amount == null -> "$quantity · Без цены"
                else -> "$quantity × ${output.price} $money/$unit"
            }
            val value = when {
                ready != null -> quantity
                amount == null -> "—"
                else -> "${amount.moneyText()} $money"
            }
            CostLine(output.title, ProductOrigin.ADD, detail, value)
        }
    }
    WizardTotal(draft, ingredients.rawCost(), currency) { goTo(4) }
    ProcessingField(draft.note, { update(draft.copy(note = it)) }, "Примечание",
        Modifier.fillMaxWidth().heightIn(min = 110.dp), placeholder = "Без примечания",
        numeric = false, singleLine = false)
}

package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.desing.theme.marengo
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ActualOutput(
    val key: Long,
    val title: String,
    val count: String = "",
    val unit: Suffix = Suffix.NO
) : java.io.Serializable

private fun DomainRecyclingProduct.initialActual() = ActualOutput(id, title, unit = countSuffix)

internal fun RecyclingItem.receipt(rows: List<ActualOutput>): List<DomainRecyclingProduct>? {
    val planned = products.map { it.product }.filterNot { it.isCompleted }.associateBy { it.id }
    if (rows.none { it.key in planned } || rows.distinctBy { it.key }.size != rows.size) return null
    val names = (products.map { it.product.title } + ingredients.map { it.title }).mapTo(mutableSetOf()) {
        it.trim().lowercase()
    }
    return rows.map { row ->
        val amount = row.count.processingValue()?.takeIf { it > 0 } ?: return null
        if (row.unit == Suffix.NO) return null
        val old = planned[row.key]
        if (old != null) {
            old.copy(count = amount, countSuffix = row.unit,
                unitPrice = convertUnitPrice(old.unitPrice, old.countSuffix, row.unit))
        } else {
            val name = row.title.trim()
            if (row.key >= 0 || name.isEmpty() || '/' in name || '\\' in name ||
                !names.add(name.lowercase())) return null
            DomainRecyclingProduct(title = name, count = amount, countSuffix = row.unit,
                recyclingId = recycling.id, idPT = recycling.idPT)
        }
    }
}

@Composable
internal fun FormHeader(title: String, subtitle: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(28.dp, 4.dp).background(fermaColors.foreground(Color.DarkGray), RoundedCornerShape(4.dp)))
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, color = fermaColors.text, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 12.sp, color = fermaColors.foreground(marengo), lineHeight = 17.sp)
        }
        IconButton(onClose) { Icon(Icons.Outlined.Close, "Закрыть", Modifier.size(20.dp)) }
    }
    HorizontalDivider(color = fermaColors.border)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptForm(
    batch: RecyclingItem, suggestions: List<String>, currency: Suffix, busy: Boolean,
    onBack: () -> Unit, onConfirm: (List<DomainRecyclingProduct>) -> Unit
) {
    val plans = batch.products.map { it.product }.filterNot { it.isCompleted }
    var rows by rememberSaveable { mutableStateOf(plans.map { it.initialActual() }) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val actual = batch.receipt(rows)
    val today = remember { LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.forLanguageTag("ru"))) }
    val blocked = (batch.products.map { it.product.title } + batch.ingredients.map { it.title })
        .map { it.trim().lowercase() }.toSet()
    val available = suggestions.filter { it.lowercase() !in blocked && rows.none { row -> row.title.equals(it, true) } }
    val omitted = plans.filter { plan -> rows.none { it.key == plan.id } }
    fun change(row: ActualOutput) { rows = rows.map { if (it.key == row.key) row else it } }
    fun add(row: ActualOutput) { rows = rows + row; adding = false }
    val nextKey = minOf(rows.minOfOrNull { it.key } ?: 0L, 0L) - 1
    Column(Modifier.fillMaxSize()) {
        FormHeader("Готово сейчас", "Партия № ${batch.recycling.id}  ·  $today", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                WizardHeading("Сколько получилось?")
                Text("Укажите количество для каждого продукта.", fontSize = 13.sp, lineHeight = 19.sp, color = fermaColors.foreground(marengo))
            }
            rows.forEach { row ->
                key(row.key) {
                    val plan = plans.find { it.id == row.key }
                    val canOmit = row.key < 0 || rows.count { it.key > 0 } > 1
                    ProcessingCard {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProcessingIcon()
                                if (plan != null) {
                                    Column(Modifier.weight(1f)) {
                                        Text(plan.title, color = fermaColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        if (plan.count > 0 && processingCompact())
                                            Text("План ${plan.quantityLabel()}", fontSize = 12.sp, color = fermaColors.foreground(marengo))
                                    }
                                    if (plan.count > 0 && !processingCompact())
                                        Text("План ${plan.quantityLabel()}", fontSize = 12.sp, color = fermaColors.foreground(marengo))
                                } else Box(Modifier.weight(1f)) {
                                    ProcessingName(row.title, { change(row.copy(title = it)) }, available)
                                }
                                if (canOmit) IconButton({ rows = rows - row }, Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Close, "Убрать из приёмки · ${row.title}", Modifier.size(18.dp))
                                }
                            }
                            FermaFieldPair(1.4f, first = { modifier ->
                                ProcessingField(row.count, { change(row.copy(count = it)) }, "Количество",
                                    modifier, description = "Количество · ${row.title}")
                            }, second = { modifier ->
                                ProcessingUnit(row.unit, { change(row.copy(unit = it)) }, modifier, row.title)
                            })
                        }
                    }
                    if (row.key < 0 && row.title.isNotBlank()) {
                        val name = row.title.trim()
                        if (name.lowercase() in blocked || rows.count { it.title.trim().equals(name, true) } > 1)
                            ProcessingHint("Такой продукт уже есть в партии.", error = true)
                        else if ('/' in name || '\\' in name) ProcessingHint("Уберите косую черту из названия.", error = true)
                    }
                }
            }
            ProcessingButton("＋ Добавить продукт", { adding = true }, Modifier.fillMaxWidth(), outlined = true)
            if (rows.any { row -> plans.any { it.id == row.key && it.count > 0 } }) {
                ProcessingButton("Заполнить по плану", {
                    rows = rows.map { row ->
                        val plan = plans.find { it.id == row.key && it.count > 0 }
                        if (plan == null) row else row.copy(count = plan.count.processingNumber(), unit = plan.countSuffix)
                    }
                }, Modifier.fillMaxWidth(), outlined = true)
            }
            if (omitted.isNotEmpty()) ProcessingHint("Остальные продукты останутся в переработке. Их можно принять позже.")
            if (actual != null && actual.any { it.unitPrice != null }) BatchTotal(actual, currency)
        }
        ProcessingFooter("На склад", { if (actual != null) onConfirm(actual) }, actual != null && !busy, onBack)
    }
    if (adding) ModalBottomSheet(onDismissRequest = { adding = false }, containerColor = fermaColors.card,
        sheetState = rememberProcessingSheetState()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            WizardHeading("Добавить продукт")
            omitted.forEach { plan ->
                BatchLine(plan.title, plan.quantityLabel(), detail = "Из этой партии",
                    onClick = { add(plan.initialActual()) })
            }
            available.forEach { name ->
                BatchLine(name, "", onClick = { add(ActualOutput(nextKey, name)) })
            }
            ProcessingButton("Ввести название", { add(ActualOutput(nextKey, "")) }, Modifier.fillMaxWidth())
            ProcessingButton("Отмена", { adding = false }, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

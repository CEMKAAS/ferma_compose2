package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.red_1
import com.zaroslikov.desing.theme.red_3
import java.time.LocalDateTime

@Composable
internal fun NoteForm(batch: RecyclingItem, busy: Boolean, onBack: () -> Unit, save: (String) -> Unit) {
    var note by rememberSaveable { mutableStateOf(batch.recycling.note) }
    Column(Modifier.fillMaxSize()) {
        FormHeader("Примечание", "Партия № ${batch.recycling.id}", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            ProcessingField(note, { note = it }, "Примечание", placeholder = "Введите текст",
                numeric = false, singleLine = false, onNoteDone = { if (!busy) save(note) })
        }
        ProcessingFooter("Сохранить", { save(note) }, !busy, onBack)
    }
}

@Composable
internal fun DeadlineForm(
    batch: RecyclingItem, busy: Boolean, onBack: () -> Unit, save: (List<DomainRecyclingProduct>) -> Unit
) {
    val pending = batch.products.map { it.product }.filterNot { it.isCompleted }
    var changes by rememberSaveable { mutableStateOf(mapOf<Long, LocalDateTime>()) }
    val start = batch.startedAt()
    val valid = changes.isNotEmpty() && changes.values.all { it > start && it.year <= 9999 }
    Column(Modifier.fillMaxSize()) {
        FormHeader("Изменить сроки", "Партия № ${batch.recycling.id}", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardHeading("Готовая продукция")
            pending.forEach { product ->
                val date = changes[product.id] ?: product.readyDateTime() ?: start
                ProcessingCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ProductLabel(product)
                        ProcessingDateTime(date) { changes = changes + (product.id to it) }
                    }
                }
                if (date <= start) ProcessingHint("Укажите срок позже начала переработки.", true)
            }
            if (batch.products.any { it.product.isCompleted })
                ProcessingHint("Уже принятую продукцию изменение сроков не затронет.")
        }
        ProcessingFooter("Сохранить", {
            save(pending.mapNotNull { p ->
                changes[p.id]?.let { d -> p.copy(readyYear = d.year, readyMonth = d.monthValue, readyDay = d.dayOfMonth,
                    readyHour = d.hour, readyMinute = d.minute, useRelativeTime = false) }
            })
        }, valid && !busy, onBack)
    }
}

@Composable
internal fun PriceForm(
    batch: RecyclingItem, currency: Suffix, busy: Boolean, onBack: () -> Unit, save: (Map<Long, Double?>) -> Unit
) {
    val products = batch.products.map { it.product }.filter { it.count > 0 }
    var changes by rememberSaveable { mutableStateOf(mapOf<Long, RawEstimate>()) }
    val valid = changes.isNotEmpty() && changes.values.all {
        it.price.isBlank() && it.total.isBlank() || it.price.processingValue() != null && it.total.processingValue() != null
    }
    Column(Modifier.fillMaxSize()) {
        FormHeader("Стоимость продукции", "Партия № ${batch.recycling.id}", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            products.forEach { p ->
                val editor = changes[p.id] ?: RawEstimate(p.unitPrice?.processingNumber().orEmpty(),
                    p.unitPrice?.times(p.count)?.moneyText().orEmpty())
                ProcessingCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProductLabel(p)
                        ProcessingPriceEditor(p.count, p.countSuffix, currency, editor) { edited ->
                            changes = changes + (p.id to edited)
                        }
                    }
                }
            }
            BatchTotal(batch.products.map { row ->
                val p = row.product
                changes[p.id]?.let { p.copy(unitPrice = it.unitPrice(p.count)) } ?: p
            }, currency, batch.ingredients.rawCost())
            if (products.size < batch.products.size) ProcessingHint("Остальные продукты можно оценить после приёмки.")
        }
        ProcessingFooter("Сохранить", {
            save(products.filter { it.id in changes }.associate { it.id to changes.getValue(it.id).unitPrice(it.count) })
        }, valid && !busy, onBack)
    }
}

@Composable
private fun ProductLabel(product: DomainRecyclingProduct) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ProcessingIcon()
        Column(Modifier.weight(1f)) {
            Text(product.title, fontSize = 15.sp, color = fermaColors.text, fontWeight = FontWeight.Bold)
            if (processingCompact()) Text(product.quantityLabel(), fontSize = 15.sp, color = fermaColors.foreground(marengo))
        }
        if (!processingCompact()) Text(product.quantityLabel(), fontSize = 15.sp, color = fermaColors.text)
    }
}

@Composable
internal fun ConfirmRemoval(
    batch: RecyclingItem, dispose: Boolean, busy: Boolean, onBack: () -> Unit, onConfirm: () -> Unit
) {
    val received = batch.products.filter { it.product.isCompleted }
    val pending = batch.products.filterNot { it.product.isCompleted }
    Column(Modifier.fillMaxSize()) {
        FormHeader(if (dispose) "Списать в утиль?" else "Удалить партию?", "Партия № ${batch.recycling.id}", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val background = fermaColors.container(if (dispose) orang_3 else red_3)
            Column(Modifier.fillMaxWidth().background(background, RoundedCornerShape(14.dp)).padding(14.dp)) {
                Text(if (dispose) "Остановить переработку" else "Отменить создание партии",
                    color = fermaColors.foreground(if (dispose) orang_6 else red_1),
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(if (dispose) "Сырьё не вернётся на склад. Партия останется в истории."
                    else "Партия и связанные с ней записи будут удалены. Это действие нельзя отменить.",
                    color = fermaColors.foreground(dark), fontSize = 14.sp, lineHeight = 19.sp)
            }
            WizardHeading(if (dispose) "Спишется в утиль" else "Вернётся на склад")
            batch.ingredients.forEach { BatchLine(it.title, it.rawLabel(), origin = it.productOrigin ?: ProductOrigin.ADD) }
            if (pending.isNotEmpty()) {
                WizardHeading("Не поступит на склад")
                pending.forEach { BatchLine(it.product.title, it.product.quantityLabel(), waiting = true) }
            }
            if (received.isNotEmpty()) {
                WizardHeading(if (dispose) "Останется на складе" else "Спишется со склада")
                received.forEach { BatchLine(it.product.title, it.product.quantityLabel()) }
            }
        }
        ProcessingFooter(if (dispose) "Списать в утиль" else "Удалить партию", onConfirm, !busy, onBack, destructive = true)
    }
}

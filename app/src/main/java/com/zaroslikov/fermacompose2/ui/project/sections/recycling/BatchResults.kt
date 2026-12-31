package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.desing.theme.marengo
import java.io.Serializable
import java.time.LocalDate

@Composable
internal fun CreatedBatch(batch: RecyclingItem, onBack: () -> Unit, onOpen: () -> Unit, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ProcessingHeader("Переработка", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(30.dp))
            Box(Modifier.size(64.dp).background(ProcessingMint, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.TaskAlt, null, Modifier.size(34.dp), tint = processingAccent)
            }
            Spacer(Modifier.height(18.dp))
            val immediate = batch.products.all { it.product.isCompleted }
            Text(if (immediate) "Продукция на складе" else "Партия № ${batch.recycling.id} создана",
                fontSize = 21.sp, fontWeight = FontWeight.Bold,
                color = fermaColors.text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            if (immediate) {
                Text("Переработка завершена", color = fermaColors.foreground(marengo), fontSize = 14.sp)
                Spacer(Modifier.height(32.dp))
                ProcessingButton("К переработке", onBack, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                ProcessingButton("Добавить ещё", onAdd, Modifier.fillMaxWidth(), outlined = true)
                return@Column
            }
            val raw = batch.ingredients.map { "${it.title} ${it.rawLabel()}" }
            Text("Со склада списано · ${raw.joinToString()}", fontSize = 14.sp, color = fermaColors.foreground(marengo), textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            batch.products.forEach { (product) ->
                Spacer(Modifier.height(10.dp))
                val ready = product.readyDateTime()
                val timing = when {
                    product.isCompleted -> "На складе"
                    ready == null -> "В переработке"
                    ready.toLocalDate() == LocalDate.now() -> "Будет готово сегодня в ${ready.toLocalTime()}"
                    else -> "Будет готово ${ready.shortMoment()}"
                }
                BatchLine(product.title, product.quantityLabel(), timing, waiting = !product.isCompleted)
            }
            Spacer(Modifier.height(34.dp))
            ProcessingButton("Открыть партию", onOpen, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            ProcessingButton("Добавить ещё", onAdd, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

@Composable
internal fun ReceivedBatch(
    batch: RecyclingItem, accepted: List<DomainRecyclingProduct>, currency: Suffix,
    onBack: () -> Unit, onContinue: () -> Unit
) {
    val done = batch.products.all { it.product.isCompleted }
    Column(Modifier.fillMaxSize()) {
        ProcessingHeader("Партия № ${batch.recycling.id}", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProcessingHint("Поступило на склад\n${batch.receiptMoment().shortMoment()}")
            WizardHeading("Готовая продукция")
            accepted.forEach { BatchLine(it.title, it.quantityLabel()) }
            if (accepted.any { it.unitPrice != null }) BatchTotal(accepted, currency)
            ProcessingHint(if (done) "Партия завершена. Продукция появилась на складе."
                else "Остальные продукты остаются в переработке.")
        }
        ProcessingFooter(if (done) "К истории" else "К партии", onContinue)
    }
}

/** Сохраняется на время показа результата, в том числе при повороте экрана. */
internal data class RemovalSummary(val raw: List<Line>, val received: List<Line>) : Serializable {
    data class Line(val title: String, val count: Double, val unit: Suffix, val origin: ProductOrigin) : Serializable

    companion object {
        fun from(batch: RecyclingItem) = RemovalSummary(
            batch.ingredients.map { Line(it.title, it.count, it.countSuffix, it.productOrigin ?: ProductOrigin.ADD) },
            batch.products.map { it.product }.filter { it.isCompleted }
                .map { Line(it.title, it.count, it.countSuffix, ProductOrigin.ADD) }
        )
    }
}

@Composable
internal fun RemovedBatch(id: Long, disposed: Boolean, summary: RemovalSummary?, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ProcessingHeader(if (disposed) "Утилизация" else "Удаление партии", onClose)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProcessingHint(if (disposed) "Партия № $id прервана. Сырьё списано в утиль."
                else "Партия № $id удалена. Остатки на складе пересчитаны.")
            if (summary != null) {
                if (summary.raw.isNotEmpty()) {
                    WizardHeading(if (disposed) "Списано в утиль" else "Вернулось на склад")
                    summary.raw.forEach {
                        BatchLine(it.title, "${it.count.processingNumber()} ${it.unit.processingSymbol()}", origin = it.origin)
                    }
                }
                if (summary.received.isNotEmpty()) {
                    WizardHeading(if (disposed) "Осталось на складе" else "Списано со склада")
                    summary.received.forEach { BatchLine(it.title, "${it.count.processingNumber()} ${it.unit.processingSymbol()}") }
                }
            }
        }
        ProcessingFooter("К переработке", onClose)
    }
}

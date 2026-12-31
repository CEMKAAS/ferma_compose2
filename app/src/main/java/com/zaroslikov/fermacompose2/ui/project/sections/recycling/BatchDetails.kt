package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_6
import com.zaroslikov.desing.theme.red_1
import com.zaroslikov.desing.theme.violet_10
import com.zaroslikov.desing.theme.white
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val readyTime = DateTimeFormatter.ofPattern("d MMMM в HH:mm", Locale.forLanguageTag("ru"))

@Composable
internal fun DomainRecyclingProduct.quantityLabel(): String =
    if (count > 0) "${count.processingNumber()} ${countSuffix.processingSymbol()}" else "—"

@Composable
internal fun DomainWriteOffTable.rawLabel(): String = "${count.processingNumber()} ${countSuffix.processingSymbol()}"

@Composable
internal fun BatchLine(
    title: String, value: String, detail: String? = null, origin: ProductOrigin = ProductOrigin.ADD,
    waiting: Boolean = false, onClick: (() -> Unit)? = null
) {
    ProcessingCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (waiting) {
                Box(Modifier.size(38.dp).background(fermaColors.container(violet_10), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.SoupKitchen, null, Modifier.size(21.dp), tint = processingViolet)
                }
            } else ProcessingIcon(origin)
            Column(Modifier.weight(1f)) {
                Text(title, color = fermaColors.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
                if (detail != null) Text(detail, color = fermaColors.foreground(marengo), fontSize = 12.sp, lineHeight = 17.sp)
            }
            if (!processingCompact()) Text(value, color = fermaColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (onClick != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = fermaColors.foreground(marengo))
        }
        if (processingCompact() && value.isNotBlank()) {
            Text(value, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), color = fermaColors.text,
                fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BatchStatus(batch: RecyclingItem) {
    val single = batch.products.singleOrNull()?.product
    val stopped = batch.isInterrupted
    val completed = batch.products.count { it.product.isCompleted }
    val done = completed == batch.products.size && !stopped
    val fraction = batch.batchProgress()
    val percent = "${(fraction * 100).roundToInt()} %"
    val status = when {
        stopped -> "Прервана"
        done && single != null -> "На складе"
        single != null -> percent
        else -> "На складе $completed из ${batch.products.size}"
    }
    val compact = processingCompact()
    val colors = when {
        stopped -> listOf(marengo, dark)
        done -> listOf(ProcessingGreen, Color(0xFF005B47))
        else -> listOf(Color(0xFF8052E6), Color(0xFF5421B9))
    }
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(colors), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.Autorenew, null, Modifier.size(19.dp), tint = white)
            Text(single?.title ?: "Готовность партии", Modifier.weight(1f), color = white, fontSize = 14.sp,
                lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
            if (!compact) Text(status, color = white, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (compact) Text(status, color = white, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(when {
            single == null -> percent
            single.count == 0.0 -> "Количество не указано"
            else -> single.quantityLabel()
        }, color = white, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0x4DFFFFFF))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(white, RoundedCornerShape(50)))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = white)
            if (done || stopped) {
                val date = batch.historyMoment()?.shortMoment()
                val label = when {
                    date == null -> "Дата прерывания неизвестна"
                    done -> "Поступило $date"
                    else -> "Прервана $date"
                }
                Text(label, color = white, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            } else {
                val last = batch.products.filterNot { it.product.isCompleted }.maxByOrNull { it.minutesLeft ?: 0L }
                val time = if (single?.useRelativeTime == true) last?.minutesLeft?.remainingLabel()
                    else last?.product?.readyDateTime()?.shortMoment()
                if (compact) {
                    Column {
                        Text(batch.startedAt().shortMoment(), color = white, fontSize = 13.sp)
                        Text(time ?: "Без срока", color = white, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(batch.startedAt().shortMoment(), Modifier.weight(1f), color = white,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Outlined.East, null, Modifier.size(19.dp), tint = white)
                    Text(time ?: "Без срока", Modifier.weight(1.2f), color = white, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun BatchProducts(batch: RecyclingItem) {
    batch.products.forEach { line ->
        val p = line.product
        val ended = batch.isInterrupted && !p.isCompleted
        val tint = when { ended -> fermaColors.foreground(marengo); p.isCompleted -> processingAccent; else -> processingViolet }
        ProcessingCard {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(if (p.isCompleted) ProcessingMint else fermaColors.container(violet_10),
                    RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(if (p.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.Autorenew,
                        null, Modifier.size(19.dp), tint = tint)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (processingCompact()) {
                        Text(p.title, color = fermaColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(p.quantityLabel(), color = fermaColors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    } else Row {
                        Text(p.title, Modifier.weight(1f), color = fermaColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(p.quantityLabel(), color = fermaColors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    val status = when {
                        ended -> "Прервано"
                        p.isCompleted -> "На складе"
                        p.useRelativeTime -> line.minutesLeft?.remainingLabel()
                        else -> p.readyDateTime()?.shortMoment()
                    }
                    Row {
                        Text(status ?: "Без срока", Modifier.weight(1f), color = tint, fontSize = 12.sp)
                        Text("${(line.progress * 100).roundToInt()} %", color = tint, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold)
                    }
                    ProcessingProgress(line.progress, Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
internal fun BatchTotal(
    products: List<DomainRecyclingProduct>, currency: Suffix, rawCost: Double? = null, onEdit: (() -> Unit)? = null
) {
    if (products.none { it.count > 0 }) return
    val total = knownOutputTotal(products.map { product -> product.unitPrice?.times(product.count) })
    ProcessingTotal(total, rawCost, currency, onEdit = onEdit)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BatchDetails(
    batch: RecyclingItem, currency: Suffix, archived: Boolean, onBack: () -> Unit, navigate: (BatchPage) -> Unit
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var selectedRaw by rememberSaveable { mutableStateOf<Long?>(null) }
    val stopped = batch.isInterrupted
    val pending = !stopped && batch.products.any { !it.product.isCompleted }
    val editable = !archived && !stopped
    val one = batch.products.singleOrNull()?.product
    Column(Modifier.fillMaxSize()) {
        ProcessingHeader("Партия № ${batch.recycling.id}", onBack) {
            if (editable) IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreHoriz, "Действия с партией", tint = fermaColors.text)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BatchStatus(batch)
            if (one == null) BatchProducts(batch)
            if (!stopped) BatchTotal(batch.products.map { it.product }, currency, batch.ingredients.rawCost(),
                if (editable) ({ navigate(BatchPage.PRICES) }) else null)
            if (batch.ingredients.isNotEmpty()) WizardHeading("Сырьё")
            batch.ingredients.forEach { raw ->
                BatchLine(raw.title, raw.rawLabel(), origin = raw.productOrigin ?: ProductOrigin.ADD,
                    onClick = { selectedRaw = raw.id })
            }
            if (stopped) ProcessingHint(
                if (batch.products.any { it.product.isCompleted })
                    "Переработка прервана. Сырьё списано в утиль. Принятая продукция осталась на складе."
                else "Переработка прервана. Сырьё списано в утиль."
            )
            if (pending && one != null) {
                val time = one.readyDateTime()?.format(readyTime)
                ProcessingHint(listOfNotNull(
                    time?.let { "Плановая готовность $it." },
                    if (one.count == 0.0) "При завершении укажите фактическое количество."
                    else "При приёмке можно уточнить количество."
                ).joinToString(" "))
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(fermaColors.container(ghostly_white))
                .clickable(enabled = editable, onClickLabel = "Изменить примечание") { navigate(BatchPage.NOTE) }
                .heightIn(min = 108.dp).padding(12.dp)) {
                Text("Примечание", color = fermaColors.foreground(marengo), fontSize = 12.sp)
                Text(batch.recycling.note.ifBlank { if (editable) "Введите текст" else "Без примечания" },
                    color = fermaColors.foreground(marengo), fontWeight = FontWeight.Medium, fontSize = 15.sp)
            }
        }
        if (pending && editable) ProcessingFooter("Готово сейчас", { navigate(BatchPage.RECEIVE) })
        else if (!pending) ProcessingFooter("К истории", { navigate(BatchPage.HISTORY) })
    }

    batch.ingredients.find { it.id == selectedRaw }?.let { raw ->
        ModalBottomSheet(onDismissRequest = { selectedRaw = null }, containerColor = fermaColors.card,
            sheetState = rememberProcessingSheetState()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardHeading(if (raw.productOrigin == ProductOrigin.EXPENSES) "Покупки" else "Своя продукция")
                val cost = raw.priceAll?.let { "Стоимость ${it.moneyText()} ${(raw.priceSuffix ?: currency).processingSymbol()}" }
                BatchLine(raw.title, raw.rawLabel(), cost, raw.productOrigin ?: ProductOrigin.ADD)
                ProcessingButton("Закрыть", { selectedRaw = null }, Modifier.fillMaxWidth(), outlined = true)
            }
        }
    }
    if (menu && editable) ModalBottomSheet(onDismissRequest = { menu = false }, containerColor = fermaColors.card,
        sheetState = rememberProcessingSheetState()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            WizardHeading("Действия с партией")
            val actions = buildList {
                if (pending) {
                    add(Triple("Готово сейчас", Icons.Outlined.CheckCircle, BatchPage.RECEIVE))
                    add(Triple("Изменить сроки", Icons.Outlined.EditCalendar, BatchPage.DEADLINES))
                    add(Triple("Списать в утиль", Icons.Outlined.DeleteOutline, BatchPage.DISPOSE))
                }
                add(Triple("Удалить партию", Icons.Outlined.DeleteForever, BatchPage.DELETE))
            }
            actions.forEach { (title, icon, next) ->
                val color = when (next) {
                    BatchPage.DELETE -> fermaColors.foreground(red_1)
                    BatchPage.DISPOSE -> fermaColors.foreground(orang_6)
                    else -> processingAccent
                }
                Row(Modifier.fillMaxWidth().clickable { menu = false; navigate(next) }
                    .heightIn(min = 56.dp).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = color)
                    Text(title, Modifier.weight(1f), color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Outlined.ChevronRight, null, tint = fermaColors.foreground(marengo))
                }
            }
            ProcessingButton("Закрыть", { menu = false }, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

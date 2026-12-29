package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.*
import java.time.format.DateTimeFormatter

@Composable
internal fun FeedDetails(
    batch: FeedBatch, animals: Map<Long, FeedAnimal>, archived: Boolean,
    vm: FeedViewModel, history: () -> Unit
) {
    val plan = batch.plan
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    val canGive = !archived && batch.remaining > 0
    val size = batch.servingSize()
    val price = if (batch.remaining > 0 && size > 0 && size <= batch.remaining + 1e-10 && batch.remainingCost > 0)
        FeedMath.proportion(batch.remainingCost, size, batch.remaining).takeIf { it > 0 } else null
    val close = { vm.open() }
    val assign = { vm.open(FeedAction.ASSIGN, batch) }
    val editSchedule = { vm.open(FeedAction.SCHEDULE, batch) }
    val editRecipients = { vm.open(FeedAction.RECIPIENTS, batch) }
    val give = { vm.open(FeedAction.GIVE, batch) }
    val ingredients = remember(batch.ingredients) { batch.ingredients.groupBy { it.input.key } }
    val own = ingredients.isNotEmpty() && ingredients.keys.all { it.origin == ProductOrigin.ADD }
    val last = batch.events.maxByOrNull { it.actual }
    FeedPage(batch.name, close, actions = {
        if (!archived) FeedActions(batch, vm, give)
    }) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FeedBalance(batch)
            vm.error?.let { ErrorText(it) }
            batch.warning?.let { ErrorText(it) }
            if (batch.remaining > 0 && batch.shortOnFeed() && batch.warning == null) {
                ErrorText("Осталось ${batch.remaining.pretty()} $unit. На полную порцию нужно ${size.pretty()} $unit.")
            }
            if (plan != null && plan.portions.isNotEmpty()) {
                val next = batch.next
                val schedule = when {
                    !plan.automatic -> "Вручную"
                    plan.paused -> "Расписание на паузе"
                    next == null -> "Нет запланированных выдач"
                    else -> "${next.feedDay()} в ${next.feedTime()}"
                }
                val subtitle = when {
                    !plan.automatic -> "По кнопке «Покормить»"
                    plan.end == null && plan.everyDays == 1 && plan.weekdays.isEmpty() ->
                        "Ежедневно в " + plan.slots.joinToString(if (plan.slots.size == 2) " и " else ", ") { it.time }
                    else -> FeedScheduleDraft.from(plan).summary + "  ·  " + plan.slots.joinToString { it.time }
                }
                FeedRow(FeedKind.Time, schedule, subtitle, "${size.pretty()} $unit",
                    if (price != null && !own) "${price.cash()} $currency" else "за раз",
                    showChevron = false, onClick = if (canGive) editSchedule else null)
            }
            if (ingredients.isNotEmpty()) FeedBatchSource(batch, ingredients)
            if (plan != null && plan.portions.isNotEmpty()) {
                RecipientList(batch, animals, price, onEdit = if (canGive) editRecipients else null)
            } else if (batch.remaining > 0) {
                FeedRow(FeedKind.Animal, "Получатели не выбраны",
                    if (canGive) "Настроить кормление" else "Без расписания", onClick = if (canGive) assign else null)
            }
            val note = when {
                last?.disposal == true -> "Утилизировано ${last.quantity.pretty()} $unit."
                last != null -> null
                batch.legacyId != null -> "Корм перенесён из покупок."
                else -> "Сырьё в резерве до окончания партии. " +
                    if (batch.next != null) "Выдача начнётся по расписанию." else "Корм пока не выдавался."
            }
            if (note != null) FeedNote(note, icon = Icons.Outlined.Check)
        }
        if (!canGive || plan?.automatic == true) {
            HorizontalDivider(color = FeedLine)
            FeedButton("История выдач", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                enabled = !vm.busy, onClick = history)
        } else {
            FeedFooter("История", "Покормить", true, vm.busy, history, give)
        }
    }
}

@Composable
private fun RecipientList(
    batch: FeedBatch, animals: Map<Long, FeedAnimal>, price: Double?, onEdit: (() -> Unit)?
) {
    val parts = batch.plan?.portions.orEmpty()
    val amount = batch.servingSize()
    val sizes = FeedMath.split(amount, parts, 12)
    val costs = price?.let { FeedMath.split(it, parts, 2) }
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    val recipients = batch.recipients(animals)
    val heads = recipients.sumOf { it.heads.toLong() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            Heading(if (recipients.size == parts.size) "Получатели - ${headLabel(heads)}" else "Получатели")
        }
        if (onEdit != null) FeedLink("Изменить", onEdit)
    }
    FeedRecipientsCard(parts) { index, part ->
        val cost = costs?.get(index)?.takeIf { it > 0 }?.let { "${it.cash()} $currency" }
        ServingRecipient(animals[part.animalId], sizes[index], amount, unit, cost, single = parts.size == 1,
            showGroupSize = true)
    }
}

@Composable
private fun FeedBalance(batch: FeedBatch) {
    val forecast = remember(batch) { batch.stockForecast()?.lastDate?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
    val unit = batch.suffix.unitText()
    Box(Modifier.fillMaxWidth().background(
        Brush.linearGradient(listOf(Color(0xFFAF5105), Color(0xFF923308))), FeedShape)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WheatIcon(Color.White)
                Text("Остаток корма", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.labelLarge)
                val remainingPercent = (100.0 * (batch.remaining / batch.quantity)).percentText()
                Text("$remainingPercent %", color = Color.White, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.Center) {
                Text("${batch.remaining.pretty()} $unit", color = Color.White, style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
                Text("из ${batch.quantity.pretty()} $unit", Modifier.align(Alignment.Bottom).padding(bottom = 3.dp),
                    color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
            FeedBar((batch.remaining / batch.quantity).toFloat(), Color(0xFFFFDB99),
                track = Color(0x55FFFFFF))
            if (forecast != null) {
                Text("Ориентировочно до $forecast", color = Color.White,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

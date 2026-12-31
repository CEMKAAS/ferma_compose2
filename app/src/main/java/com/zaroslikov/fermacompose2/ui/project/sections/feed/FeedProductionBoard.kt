package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent

@Composable
internal fun FeedProductionBoard(batches: List<FeedBatch>, onBack: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var issue by remember { mutableStateOf<Pair<Long, FeedEvent>?>(null) }
    val boardScroll = rememberLazyListState()
    val detailsScroll = key(selected) { rememberLazyListState() }
    val batch = batches.firstOrNull { it.id == selected }
    val source = batches.firstOrNull { it.id == issue?.first }
    val event = source?.events?.firstOrNull { it == issue?.second }
    val back = {
        when {
            event != null -> issue = null
            batch != null -> selected = null
            else -> onBack()
        }
    }
    val title = when {
        event != null -> "Расходы на корм"
        batch != null -> "Переработано в корм"
        else -> "Доска продукции"
    }
    FeedPage(title, back) {
        val state = when {
            event != null -> rememberLazyListState()
            batch != null -> detailsScroll
            else -> boardScroll
        }
        LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                event != null && source != null -> {
                    item { ProductionSummary(source, event) }
                    item { Heading("Расходы по животным") }
                    if (event.shares.isEmpty()) item { FeedNote("Данные о получателях не сохранились.") }
                    else item {
                        val currency = source.currency.unitText()
                        FeedRecipientsCard(event.shares, dividerStart = 0.dp) { _, share ->
                            val ratio = portionRatio(share.quantity, event.quantity)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FeedTile(FeedKind.Animal)
                                Text(share.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                Text("${share.charged.cash()} $currency", color = FeedGreen, fontWeight = FontWeight.Bold)
                            }
                            FeedBar(ratio.toFloat())
                            FeedPair("${share.quantity.pretty()} ${source.suffix.unitText()}", "${(ratio * 100).percentText()} %")
                            if (share.cost.money() != share.charged.money()) {
                                FeedPair("Стоимость порции", "${share.cost.cash()} $currency")
                            }
                        }
                    }
                    if (event.shares.isNotEmpty()) item {
                        val total = event.shares.sumOf { it.charged }
                        FeedPair("Начислено за выдачу", "${total.cash()} ${source.currency.unitText()}", FeedGreen)
                        if (total.money() != event.cost.money()) FeedNote("Часть стоимости уже учтена при покупке.")
                    }
                    item { BoardBalance(source) }
                }
                batch != null -> {
                    item { ProductionSummary(batch) }
                    item { Heading(if (batch.legacyId == null) "Зарезервировано при создании" else "Состав партии") }
                    if (batch.ingredients.isEmpty()) item { FeedNote("Состав партии не сохранён.") }
                    batch.ingredients.groupBy { it.input.key }.forEach { (key, rows) ->
                        item {
                            val cost = rows.sumOf { it.cost }
                            FeedRow(if (key.origin == ProductOrigin.ADD) FeedKind.Own else FeedKind.Buy,
                                key.receiptTitle(), key.source(), "${rows.sumOf { it.input.amount }.pretty()} ${key.suffix.unitText()}",
                                if (cost > 0) "${cost.cash()} ${batch.currency.unitText()}" else "")
                        }
                    }
                    item { Heading(if (batch.events.any { it.disposal }) "Выдачи и утилизация" else "Выдано из партии") }
                    val events = batch.events.sortedByDescending { it.actual }
                    if (events.none { !it.disposal }) item { FeedNote("Выдач пока нет.") }
                    items(events) { entry -> BoardEvent(batch, entry) { issue = batch.id to entry } }
                    item { BoardBalance(batch) }
                }
                batches.isEmpty() -> item { FeedNote("Здесь появятся приготовленные партии корма.") }
                else -> items(batches, key = { it.id }) { row ->
                    BoardBatch(row, open = { selected = row.id }, showEvent = { issue = row.id to it })
                }
            }
        }
        if (batch != null && event != null) {
            FeedFooter("Назад", "На доску", true, false, back, { issue = null; selected = null })
        } else {
            val board = batch == null && event == null
            FeedButton(if (board) "История выдач" else "На доску",
                Modifier.fillMaxWidth().padding(16.dp), outlined = board, onClick = back)
        }
    }
}

@Composable
private fun BoardBatch(batch: FeedBatch, open: () -> Unit, showEvent: (FeedEvent) -> Unit) {
    val groups = batch.ingredients.groupBy { it.input.key }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            groups.entries.chunked(2).forEachIndexed { index, pair ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (key, rows) ->
                        val kind = if (key.origin == ProductOrigin.ADD) FeedKind.Own else FeedKind.Buy
                        Column(Modifier.weight(1f).fillMaxHeight().background(kind.surface, FeedShape).padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                androidx.compose.material3.Icon(kind.icon, null, Modifier.size(18.dp), tint = kind.tint)
                                Text(key.receiptTitle(), color = kind.tint, fontWeight = FontWeight.Bold)
                            }
                            Text(key.source(), style = MaterialTheme.typography.bodySmall, color = kind.tint)
                            val cost = rows.sumOf { it.cost }
                            Text("${rows.sumOf { it.input.amount }.pretty()} ${key.suffix.unitText()}" +
                                if (cost > 0) "  ·  ${cost.cash()} ${batch.currency.unitText()}" else "",
                                style = MaterialTheme.typography.labelLarge, color = kind.tint, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            val connector = FeedOutline
            if (groups.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val stroke = 1.5.dp.toPx()
                if (groups.size == 2) {
                    val x = (size.width - 10.dp.toPx()) / 4
                    for (edge in listOf(x, size.width - x)) {
                        drawLine(connector, Offset(edge, 0f), Offset(edge, center.y), stroke)
                    }
                    drawLine(connector, Offset(x, center.y), Offset(size.width - x, center.y), stroke)
                }
                val start = if (groups.size == 2) center else Offset(center.x, 0f)
                drawLine(connector, start, Offset(center.x, size.height), stroke)
            }
            FeedCard(onClick = open) {
                ProductionSummary(batch)
                FeedCompositionBar(groups.values.map { rows -> rows.sumOf { it.quantity } })
                BoardBalance(batch)
            }
        }
        val last = batch.events.filterNot { it.disposal }.maxByOrNull { it.actual }
        if (last == null) FeedNote("Выдач пока нет.")
        else {
            Text("Последняя выдача", style = MaterialTheme.typography.labelLarge, color = FeedGreen)
            BoardEvent(batch, last) { showEvent(last) }
        }
    }
}

@Composable
private fun ProductionSummary(batch: FeedBatch, event: FeedEvent? = null) {
    val date = event?.actual ?: batch.created
    Column(Modifier.fillMaxWidth().background(FeedKind.Mix.surface, FeedShape).padding(12.dp)) {
        Text("${batch.name}  ·  ${date.displayDate()}", color = FeedOrange, style = MaterialTheme.typography.bodySmall)
        Heading("${(event?.quantity ?: batch.quantity).pretty()} ${batch.suffix.unitText()}  ·  " +
            "${(event?.cost ?: batch.cost).cash()} ${batch.currency.unitText()}")
    }
}

@Composable
private fun BoardBalance(batch: FeedBatch) {
    FeedPair("Остаток партии", "${batch.remaining.pretty()} ${batch.suffix.unitText()}  ·  " +
        "${batch.remainingCost.cash()} ${batch.currency.unitText()}", FeedGreen)
}

@Composable
private fun BoardEvent(batch: FeedBatch, event: FeedEvent, open: () -> Unit) {
    FeedRow(if (event.disposal) FeedKind.Mix else FeedKind.Animal,
        if (event.disposal) "Утилизация" else event.shares.joinToString(limit = 3) { it.name }.ifEmpty { "Выдача" },
        event.actual.displayDate(), "${event.quantity.pretty()} ${batch.suffix.unitText()}",
        "${event.cost.cash()} ${batch.currency.unitText()}", onClick = if (event.disposal) null else open)
}

package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun FeedHistory(
    batches: List<FeedBatch>, animals: Map<Long, FeedAnimal>, onBack: () -> Unit,
    onEdit: ((FeedBatch, FeedEvent) -> Unit)?
) {
    var search by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    var board by rememberSaveable { mutableStateOf(false) }
    if (board) {
        FeedProductionBoard(batches) { board = false }
        return
    }
    val days = remember(batches, search) {
        feedHistory(batches, search).groupBy { it.timestamp.substringBefore('T') }
    }
    FeedPage("История корма", onBack) {
        LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item { FermaSearchField(search, { search = it }, "Поиск по корму или животному") }
            if (days.isEmpty()) item {
                Text(if (search.isBlank()) "Здесь появятся приготовленные партии и выдачи." else "Ничего не найдено",
                    color = FeedMuted)
            }
            days.forEach { (date, rows) ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val day = date.feedDay()
                        Heading(day)
                        if (day == "Сегодня" || day == "Вчера") {
                            Text(LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))),
                                style = MaterialTheme.typography.labelMedium, color = FeedGreen)
                        }
                    }
                }
                items(rows) { row ->
                    val batch = row.batch
                    val event = row.event
                    val unit = batch.suffix.unitText()
                    if (event == null) {
                        val keys = batch.ingredients.map { it.input.key }.distinct()
                        val kind = when (keys.singleOrNull()?.origin) {
                            ProductOrigin.ADD -> FeedKind.Own
                            ProductOrigin.EXPENSES -> FeedKind.Buy
                            else -> FeedKind.Mix
                        }
                        val source = keys.singleOrNull()?.source() ?: keys.joinToString(" и ") { it.title }
                        val title = if (keys.size > 1) "Создана партия «${batch.name}»" else batch.name
                        FeedRow(kind, title, "${row.timestamp.feedTime()}  ·  ${source.ifEmpty { "Приготовлено" }}",
                            "+${batch.quantity.pretty()} $unit")
                    } else {
                        val edit: (() -> Unit)? = if (onEdit != null && !event.disposal) {
                            { onEdit(batch, event) }
                        } else null
                        HistoryEventCard(batch.name, row.timestamp.feedTime(), event, animals, unit, edit)
                    }
                }
            }
            if (batches.isNotEmpty() && search.isBlank()) item {
                FeedButton("Доска продукции", Modifier.fillMaxWidth(), outlined = true) { board = true }
            }
        }
    }
}

@Composable
private fun HistoryEventCard(
    name: String, time: String, event: FeedEvent, animals: Map<Long, FeedAnimal>,
    unit: String, onEdit: (() -> Unit)?
) {
    FeedCard(onClick = onEdit, padding = 14.dp, gap = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                event.disposal -> FeedTile(FeedKind.Mix)
                event.planned != null -> FeedTile(FeedKind.Time, contentDescription = "Автоматическая выдача")
                else -> FeedTile(FeedKind.Time, icon = Icons.Outlined.TouchApp, contentDescription = "Ручная выдача")
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (onEdit != null) {
                        Icon(Icons.Outlined.Edit, "Редактировать выдачу", Modifier.size(18.dp), tint = FeedGreen)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (event.disposal) "$time  ·  Утилизация" else time, Modifier.weight(1f),
                        color = FeedMuted, style = MaterialTheme.typography.bodySmall)
                    Text("−${event.quantity.pretty()} $unit", Modifier.widthIn(max = 112.dp), color = FeedOrange,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                }
            }
        }
        if (event.shares.isNotEmpty()) HorizontalDivider(color = FeedLine)
        event.shares.forEach { share ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val animal = animals[share.animalId]
                if (animal != null) RecipientTile(animal) else FeedTile(FeedKind.Animal)
                Column(Modifier.weight(1f)) {
                    Text(share.name, style = MaterialTheme.typography.bodyMedium)
                    if (event.shares.size > 1) {
                        val percent = (portionRatio(share.quantity, event.quantity) * 100).percentText()
                        Text("$percent %", color = FeedMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("${share.quantity.pretty()} $unit", Modifier.widthIn(max = 112.dp), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

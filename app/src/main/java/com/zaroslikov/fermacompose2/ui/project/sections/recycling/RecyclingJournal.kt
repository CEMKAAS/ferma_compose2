package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaJournalHeader
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDate
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDayGap
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDayItems
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalItemMotion
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.rememberJournalDays
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_16
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.desing.theme.violet_10
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val journalTime = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.forLanguageTag("ru"))

private fun Int.batchForm(one: String, few: String, many: String) = when {
    this % 100 in 11..14 -> many
    this % 10 == 1 -> one
    this % 10 in 2..4 -> few
    else -> many
}

internal fun searchSummary(count: Int) = if (count == 1) "Найдена одна партия"
else count.batchForm("Найдена $count партия", "Найдены $count партии", "Найдено $count партий")

internal fun showBatchesLabel(count: Int) = "Показать $count " + count.batchForm("партию", "партии", "партий")

internal fun RecyclingItem.matchesJournal(query: String, completed: Boolean): Boolean {
    if (isInterrupted || products.isEmpty()) return false
    if (products.all { it.product.isCompleted } != completed) return false
    val term = query.trim()
    return term.isEmpty() || products.any { it.product.title.contains(term, ignoreCase = true) } ||
        ingredients.any { it.title.contains(term, ignoreCase = true) }
}

@Composable
internal fun RecyclingJournal(
    items: List<RecyclingItem>,
    archived: Boolean,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onHistory: () -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var completed by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val visible = remember(items, search, completed) { items.filter { it.matchesJournal(search, completed) } }
    val days = rememberJournalDays(
        visible,
        filterKey = if (completed || search.isNotBlank()) search to completed else null,
        key = { it.recycling.id }
    ) { with(it.recycling) { journalDate(year, month, day) } }
    val empty = items.isEmpty() && search.isBlank() && !completed
    val listState = key(search, completed, visible.isEmpty()) { rememberLazyListState() }

    Box(Modifier.fillMaxSize().background(fermaColors.background)) {
        Column(Modifier.fillMaxSize()) {
            FermaJournalHeader(
                listState = listState,
                title = stringResource(R.string.recycling_detail_title),
                query = search,
                onQueryChange = { search = it },
                searchPlaceholder = "Поиск по сырью и продукции",
                actionDescription = "Фильтр",
                onActionClick = { filters = true },
                actionContainerColor = if (completed) ProcessingMint else fermaColors.container(ghostly_white),
                actionContentColor = if (completed) processingAccent else fermaColors.text
            ) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(22.dp))
            }
            if (visible.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                ) {
                    if (empty) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmptyIcon(Icons.Outlined.Science, fermaColors.foreground(blue_16), fermaColors.container(blue_3))
                            EmptyIcon(Icons.Outlined.Autorenew, processingViolet, fermaColors.container(violet_10))
                            Icon(painterResource(R.drawable.icon_add_product), null,
                                Modifier.size(52.dp).background(fermaColors.container(orang_3), RoundedCornerShape(16.dp)).padding(14.dp),
                                tint = fermaColors.warning)
                        }
                    }
                    Text(
                        when {
                            search.isNotBlank() -> "Ничего не найдено"
                            completed -> "Нет завершённых партий"
                            empty -> "Пока нет партий"
                            else -> "Нет партий в работе"
                        },
                        color = fermaColors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    if (search.isNotBlank()) {
                        TextButton(onClick = { search = "" }) { Text("Сбросить поиск", color = processingAccent) }
                    } else if (empty && !archived) {
                        Text(
                            "Выберите сырьё со склада и укажите, какую продукцию хотите получить.",
                            fontSize = 14.sp, color = fermaColors.foreground(marengo), textAlign = TextAlign.Center
                        )
                        ProcessingButton("Добавить переработку", onCreate)
                    }
                    TextButton(onHistory) { Text("История переработки", color = processingAccent) }
                    if (!empty && !archived) Spacer(Modifier.height(64.dp))
                }
            } else {
                key(search, completed) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxHeight(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 86.dp),
                        verticalArrangement = Arrangement.spacedBy(journalDayGap)
                    ) {
                        if (search.isNotBlank()) {
                            item {
                                Text(searchSummary(visible.size), fontSize = 14.sp, color = fermaColors.text,
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                        journalDayItems(days, cardSpacing = 10.dp) { _, _, batch ->
                            JournalBatch(batch, completed) { onOpen(batch.recycling.id) }
                        }
                        if (search.isNotBlank()) {
                            item(key = "reset-search") {
                                TextButton({ search = "" }, journalItemMotion().fillMaxWidth()) {
                                    Text("Сбросить поиск", color = processingAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!empty && !archived) {
            FloatingActionButton(
                onClick = onCreate,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 8.dp).size(48.dp),
                shape = RoundedCornerShape(14.dp),
                containerColor = processingAccent,
                contentColor = fermaColors.onAccent
            ) { Icon(Icons.Filled.Add, "Добавить переработку") }
        }
    }

    if (filters) {
        JournalFilters(
            completed = completed,
            countFor = { done -> items.count { it.matchesJournal(search, done) } },
            onDismiss = { filters = false },
            onApply = {
                completed = it
                filters = false
            },
            onHistory = {
                filters = false
                onHistory()
            }
        )
    }
}

@Composable
private fun EmptyIcon(icon: ImageVector, tint: Color, background: Color) {
    Icon(icon, null, modifier = Modifier.size(52.dp).background(background, RoundedCornerShape(16.dp)).padding(14.dp), tint = tint)
}

@Composable
private fun JournalBatch(item: RecyclingItem, completed: Boolean, onOpen: () -> Unit) {
    val progress = item.batchProgress()
    val accent = if (completed) processingAccent else processingViolet
    ProcessingCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BatchProductRows(item.products)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProcessingProgress(progress, Modifier.weight(1f))
                Text("${(progress * 100).roundToInt()} %", fontSize = 14.sp, lineHeight = 16.sp, color = accent, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = accent)
                val next = item.products.filterNot { it.product.isCompleted }.minByOrNull { it.minutesLeft ?: Long.MAX_VALUE }
                val time = when {
                    completed -> "На складе · ${item.receiptMoment().shortMoment()}"
                    next?.minutesLeft == null -> "Без срока"
                    next.minutesLeft == 0L || next.product.useRelativeTime -> next.minutesLeft.remainingLabel()
                    else -> next.product.readyDateTime()?.format(journalTime).orEmpty()
                }
                Text(time, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = fermaColors.foreground(marengo))
            }
            if (item.ingredients.isNotEmpty()) {
                val names = item.ingredients.take(2).map {
                    "${it.title} ${it.count.processingNumber()} ${it.countSuffix.processingSymbol()}"
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.icon_add_product), null, Modifier.size(16.dp), tint = processingAccent)
                    IngredientSummary(names, item.ingredients.size)
                }
            }
        }
    }
}

@Composable
internal fun BatchProductRows(
    products: List<RecyclingProductItem>, modifier: Modifier = Modifier, history: Boolean = false
) {
    val stacked = history || (products.size > 1 && processingCompact())
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        products.forEachIndexed { index, (product) ->
            if (index > 0) HorizontalDivider(color = fermaColors.border)
            if (stacked) {
                Column {
                    Text(product.title, color = fermaColors.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(if (product.count > 0) product.quantityLabel() else "Без количества",
                        fontSize = 13.sp, color = fermaColors.foreground(marengo))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(product.title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold, color = fermaColors.text)
                    if (product.count > 0 || products.size > 1) {
                        Text(product.quantityLabel(), fontSize = 16.sp, lineHeight = 19.sp,
                            fontWeight = FontWeight.Bold, color = fermaColors.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun IngredientSummary(names: List<String>, total: Int) {
    val style = LocalTextStyle.current.copy(
        fontSize = 13.sp, lineHeight = 18.sp, color = fermaColors.foreground(marengo), fontWeight = FontWeight.Medium
    )
    val emphasis = processingAccent
    fun summary(count: Int) = buildAnnotatedString {
        append(names.take(count).joinToString(" · "))
        if (total > count) withStyle(SpanStyle(emphasis, fontWeight = FontWeight.Bold)) {
            append(" · ещё ${total - count}")
        }
    }
    BoxWithConstraints {
        val measurer = rememberTextMeasurer()
        val label = summary(names.size)
        val shorten = names.size > 1 && measurer.measure(label, style).size.width > constraints.maxWidth
        Text(if (shorten) summary(1) else label, style = style)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalFilters(
    completed: Boolean,
    countFor: (Boolean) -> Int,
    onDismiss: () -> Unit,
    onApply: (Boolean) -> Unit,
    onHistory: () -> Unit
) {
    var chosen by rememberSaveable { mutableStateOf(completed) }
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = fermaColors.card,
        sheetState = rememberProcessingSheetState()
    ) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Фильтр", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = fermaColors.text)
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Закрыть") }
            }
            Text("Состояние партии", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = fermaColors.text)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false, true).forEach { done ->
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        Modifier.fillMaxWidth().border(1.dp, if (done == chosen) processingAccent else fermaColors.border, shape)
                            .selectable(done == chosen, role = Role.RadioButton) { chosen = done }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.Autorenew, null,
                            tint = if (done) processingAccent else processingViolet)
                        Column(Modifier.weight(1f)) {
                            Text(if (done) "Завершённые" else "В работе", fontWeight = FontWeight.Bold, color = fermaColors.text)
                            Text(if (done) "Все продукты на складе" else "Есть непринятая продукция", fontSize = 12.sp, color = fermaColors.foreground(marengo))
                        }
                        RadioButton(selected = done == chosen, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = processingAccent))
                    }
                }
            }
            TextButton(onHistory, Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.History, null, tint = processingAccent)
                Text("История переработки", Modifier.weight(1f).padding(start = 8.dp), color = processingAccent)
                Icon(Icons.Outlined.ChevronRight, null, tint = fermaColors.foreground(marengo))
            }
        }
        ProcessingFooter(showBatchesLabel(countFor(chosen)), { onApply(chosen) },
            onCancel = { onApply(false) }, cancelText = "Сбросить")
    }
}

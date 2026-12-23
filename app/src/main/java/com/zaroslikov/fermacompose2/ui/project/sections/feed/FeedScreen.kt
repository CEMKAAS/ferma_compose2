package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.zaroslikov.desing.theme.nunitoWithWeights
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.*

private enum class StockFilter { Available, Short, NoStock }

@Composable
internal fun FeedScreen(vm: FeedViewModel = hiltViewModel()) {
    val loaded by vm.ui.collectAsState()
    val ui = loaded
    if (ui == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            vm.error?.let { ErrorText(it) } ?: CircularProgressIndicator()
        }
        return
    }
    val colors = MaterialTheme.colorScheme.copy(primary = FeedGreen, surface = Color.White, onSurface = FeedInk,
        onSurfaceVariant = FeedMuted, surfaceContainer = Color.White, surfaceContainerHigh = Color.White)
    val typography = MaterialTheme.typography
    val feedTypography = remember(typography) {
        fun androidx.compose.ui.text.TextStyle.feedStyle() = copy(fontFamily = nunitoWithWeights, letterSpacing = 0.sp)
        with(typography) {
            copy(
                titleLarge = titleLarge.feedStyle(), titleMedium = titleMedium.feedStyle(),
                titleSmall = titleSmall.feedStyle(), headlineMedium = headlineMedium.feedStyle(),
                bodyLarge = bodyLarge.feedStyle(), bodyMedium = bodyMedium.feedStyle(),
                bodySmall = bodySmall.feedStyle(), labelLarge = labelLarge.feedStyle(),
                labelMedium = labelMedium.feedStyle()
            )
        }
    }
    MaterialTheme(colorScheme = colors, typography = feedTypography) {
        CompositionLocalProvider(LocalContentColor provides FeedInk) {
            FeedContent(ui, vm)
        }
    }
}

@Composable
private fun FeedContent(ui: FeedUi, vm: FeedViewModel) {
    var search by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable { mutableStateOf(false) }
    var automatic by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var state by rememberSaveable { mutableStateOf<StockFilter?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var historyBatch by rememberSaveable { mutableStateOf<Long?>(null) }
    val historyState = rememberSaveableStateHolder()
    val animals = remember(ui.state.animals) { ui.state.animals.associateBy { it.id } }
    val batches = ui.state.batches
    val stockKeys = remember(ui.state.stock) { ui.state.stock.mapTo(mutableSetOf()) { it.key } }
    val hasFilters = automatic != null || state != null
    val visible = remember(ui.state, search, automatic, state) {
        batches.filter { batch ->
            batch.remaining > 0 && (automatic == null || automatic == (batch.plan?.automatic == true)) &&
                batch.matchesFeed(search, animals) && when (state) {
                    StockFilter.Available -> !batch.shortOnFeed()
                    StockFilter.Short -> batch.shortOnFeed()
                    StockFilter.NoStock -> batch.missingIngredient(stockKeys)
                    null -> true
                }
        }
    }
    fun openHistory(id: Long? = null) {
        filters = false
        historyBatch = id
        history = true
        vm.open()
    }
    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
                top = 14.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FeedSearch(search, "Поиск корма…", Modifier.weight(1f)) { search = it }
                        Box(Modifier.size(48.dp).clip(FeedShape)
                            .background(if (hasFilters) FeedKind.Own.surface else FeedFieldBg)
                            .border(1.dp, if (hasFilters) FeedGreen else FeedOutline, FeedShape)
                            .clickable { filters = true }, Alignment.Center) {
                            Icon(Icons.Outlined.Tune, "Фильтры", Modifier.size(22.dp),
                                tint = if (hasFilters) FeedGreen else FeedInk)
                        }
                    }
                }
                if (vm.editor == null && vm.error != null) item { vm.error?.let { ErrorText(it) } }
                if (hasFilters) item {
                    FeedLink("Сбросить фильтры") { automatic = null; state = null }
                }
                if (visible.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FeedTile(FeedKind.Mix)
                        Heading(if (search.isNotBlank() || hasFilters) "Ничего не найдено" else "Нет готового корма")
                        Text(if (search.isNotBlank() || hasFilters) "Измените запрос или фильтры."
                            else "Здесь появятся запасы корма из своей продукции и покупок.",
                            color = FeedMuted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        if (batches.isNotEmpty()) FeedLink("История корма") { openHistory() }
                    }
                }
                items(visible, key = { it.id }) { batch ->
                    FeedStockCard(batch, animals) { vm.open(FeedAction.DETAILS, batch) }
                }
            }
            if (!ui.archived) {
                Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 10.dp)
                    .size(48.dp).clip(FeedShape).background(FeedGreen)
                    .clickable(enabled = !vm.busy, role = androidx.compose.ui.semantics.Role.Button) {
                        vm.open(FeedAction.RECIPE)
                    }, Alignment.Center) {
                    Icon(Icons.Outlined.Add, "Добавить корм", tint = Color.White)
                }
            }
        }
    }
    if (filters) FeedFilters(automatic, state, batches, { filters = false }, { openHistory() }) { mode, stock ->
        automatic = mode
        state = stock
        filters = false
    }
    if (history && vm.editor == null) {
        val selected = historyBatch
        historyState.SaveableStateProvider(selected ?: "all") {
            FeedHistory(if (selected == null) batches else batches.filter { it.id == selected }, animals,
                onBack = {
                    history = false
                    batches.firstOrNull { it.id == selected }?.let { vm.open(FeedAction.DETAILS, it) }
                }, onEdit = if (ui.archived) null else { batch, event ->
                    vm.open(FeedAction.EDIT_SERVING, batch, event.id)
                })
        }
    }
    val editor = vm.editor ?: return
    val batch = batches.firstOrNull { it.id == editor.batchId }
    if (editor.batchId != null && batch == null) {
        LaunchedEffect(editor, vm.busy) { if (!vm.busy) vm.checkMissing(editor) }
        return
    }
    key(editor) {
        if (editor.action == FeedAction.RECIPE) RecipeEditor(ui, vm, batch)
        else if (batch != null) {
            val back = { vm.open(FeedAction.DETAILS, batch) }
            when (editor.action) {
                FeedAction.GIVE, FeedAction.ASSIGN, FeedAction.SCHEDULE, FeedAction.RECIPIENTS ->
                    PortionEditor(ui, vm, batch, editor.action, back)
                FeedAction.EDIT_SERVING -> {
                    val event = batch.events.firstOrNull { it.id == editor.eventId && !it.disposal }
                    if (event != null && !ui.archived) {
                        PortionEditor(ui, vm, batch, editor.action, { vm.open() }, event)
                    } else LaunchedEffect(editor, vm.busy) { if (!vm.busy) vm.open() }
                }
                FeedAction.EDIT_RECIPE -> EditRecipe(ui, vm, batch, back)
                FeedAction.DISPOSE, FeedAction.DELETE -> {
                    val deleting = editor.action == FeedAction.DELETE
                    val affected = if (deleting) remember(batch, batches, animals) {
                        batch.recipientsWithoutFeed(batches, animals)
                    } else emptyList()
                    FeedConfirmation(vm, batch, ui.archived, deleting, back, recipientsWithoutFeed = affected)
                }
                else -> FeedDetails(batch, animals, ui.archived, vm) { openHistory(batch.id) }
            }
        }
    }
}

@Composable
private fun FeedStockCard(batch: FeedBatch, animals: Map<Long, FeedAnimal>, onClick: () -> Unit) {
    val plan = batch.plan
    val recipients = batch.recipients(animals)
    val unit = batch.suffix.unitText()
    val sources = batch.ingredients.map { it.input.key }.distinct()
    val kind = when (sources.singleOrNull()?.origin) {
        ProductOrigin.ADD -> FeedKind.Own
        ProductOrigin.EXPENSES -> FeedKind.Buy
        else -> FeedKind.Mix
    }
    val byTime = plan?.automatic == true
    val subtitle = when {
        sources.size > 1 -> sources.joinToString(" и ") { it.title }
        !byTime && recipients.isNotEmpty() -> "${recipients.recipientTitle()}  ·  Вручную"
        byTime -> sources.firstOrNull()?.title ?: "По расписанию"
        else -> "${sources.firstOrNull()?.title ?: "Готовый корм"}  ·  Вручную"
    }
    val showPlan = byTime || sources.size > 1 && recipients.isNotEmpty()
    FeedCard(onClick = onClick, padding = 14.dp, gap = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FeedTile(kind, wheat = true)
            Column(Modifier.weight(1f)) {
                Heading(batch.name)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
            }
            Column(Modifier.widthIn(max = 125.dp), horizontalAlignment = Alignment.End) {
                Text("${batch.remaining.pretty()} $unit", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, textAlign = TextAlign.End)
                if (batch.remaining != batch.quantity || byTime) Text("из ${batch.quantity.pretty()} $unit",
                    style = MaterialTheme.typography.bodySmall, color = FeedMuted, textAlign = TextAlign.End)
            }
        }
        FeedBar((batch.remaining / batch.quantity).toFloat())
        if (showPlan) {
            val heads = recipients.sumOf { it.heads.toLong() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Pets, null, Modifier.size(16.dp), tint = FeedGreen)
                val label = if (heads == 0L) "Получатели недоступны" else
                    "${recipients.recipientTitle()}  ·  ${headLabel(heads)}"
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = FeedKind.Time.tint)
                val times = when {
                    !byTime -> "Вручную"
                    plan.paused -> "На паузе"
                    batch.next == null -> "Расписание завершено"
                    else -> plan.slots.joinToString(if (plan.slots.size == 2) " и " else ", ") { it.time }
                }
                Text(times, Modifier.weight(1f), color = FeedMuted, style = MaterialTheme.typography.bodyMedium)
                batch.fullServings()?.let {
                    Text(it.servingLabel(), color = FeedGreen, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
        val warning = batch.warning ?: if (batch.shortOnFeed()) "Не хватает на порцию" else null
        warning?.let { ErrorText(it) }
    }
}

@Composable
private fun FeedFilters(
    automatic: Boolean?, stock: StockFilter?, batches: List<FeedBatch>, close: () -> Unit, history: () -> Unit,
    apply: (Boolean?, StockFilter?) -> Unit
) {
    var selected by remember { mutableStateOf(automatic) }
    var status by remember { mutableStateOf(stock) }
    FeedSheet("Фильтры", "", false, close, close, {
        FeedFooter("Сбросить", "Показать", true, false, { apply(null, null) }, { apply(selected, status) })
    }) {
        Spacer(Modifier.height(2.dp))
        Heading("Способ списания")
        FeedSegments("Автоматически", "Вручную", selected == false, selected != null) {
            selected = if (selected == !it) null else !it
        }
        Spacer(Modifier.height(2.dp))
        Heading("Состояние")
        @Composable
        fun option(filter: StockFilter, kind: FeedKind, title: String, subtitle: String) {
            FeedRow(kind, title, subtitle, checked = if (status == filter) true else null) {
                status = if (status == filter) null else filter
            }
        }
        option(StockFilter.Available, FeedKind.Own, "В наличии", "Можно выдать корм")
        option(StockFilter.Short, FeedKind.Time, "Не хватает на порцию", "Недостаточно остатка")
        option(StockFilter.NoStock, FeedKind.Mix, "Нет сырья", "На складе нет одного из ингредиентов")
        FeedStockLinks(batches, history)
    }
}

@Composable
private fun FeedStockLinks(batches: List<FeedBatch>, history: () -> Unit) {
    if (batches.isEmpty()) return
    val active = batches.filter { it.remaining > 0 }
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        FeedLink("История корма", history)
        if (active.isNotEmpty()) FeedLink(if (expanded) "Скрыть запас" else "Запас корма") { expanded = !expanded }
    }
    if (expanded && active.isNotEmpty()) FeedCard {
        active.groupBy { it.suffix }.forEach { (unit, group) ->
            FeedPair("Остаток", "${group.sumOf { it.remaining }.pretty()} ${unit.unitText()}")
            val daily = group.sumOf { it.daily }
            if (daily > 0) FeedPair("Расход в сутки", "${daily.pretty()} ${unit.unitText()}")
        }
        active.groupBy { it.currency }.forEach { (currency, group) ->
            FeedPair("Стоимость остатка", "${group.sumOf { it.remainingCost }.cash()} ${currency.unitText()}")
        }
        active.filter { it.daily > 0 }.minOfOrNull { it.remaining / it.daily }?.let {
            FeedPair("До окончания ближайшей партии", "${it.pretty()} дн.")
        }
        val low = active.count { it.warning != null || it.remaining <= it.daily * 3 }
        if (low > 0) FeedPair("Требуют внимания", low.toString(), FeedOrange)
    }
}

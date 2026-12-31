package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.zaroslikov.desing.components.feature.FermaJournalHeader
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.nunitoWithWeights
import com.zaroslikov.domain.repository.*
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDate
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDayGap
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDayItems
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.rememberJournalDays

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
    val colors = MaterialTheme.colorScheme.copy(primary = FeedGreen, surface = fermaColors.card, onSurface = FeedInk,
        onSurfaceVariant = FeedMuted, surfaceContainer = fermaColors.card, surfaceContainerHigh = fermaColors.card)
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
    val listState = rememberLazyListState()
    var search by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable { mutableStateOf(false) }
    var automatic by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var state by rememberSaveable { mutableStateOf<StockFilter?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var historyBatch by rememberSaveable { mutableStateOf<Long?>(null) }
    val historyState = rememberSaveableStateHolder()
    val animals = remember(ui.state.animals) { ui.state.animals.associateBy { it.id } }
    val herdSizes = remember(animals) { animals.values.mapNotNull { it.herdId }.groupingBy { it }.eachCount() }
    val batches = ui.state.batches
    val stockKeys = remember(ui.state.stock) { ui.state.stock.availableIngredients() }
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
    val days = rememberJournalDays(
        visible,
        filterKey = if (hasFilters || search.isNotBlank()) Triple(search, automatic, state) else null,
        key = { it.id }
    ) { journalDate(it.created) }
    fun openHistory(id: Long? = null) {
        filters = false
        historyBatch = id
        history = true
        vm.open()
    }
    Box(Modifier.fillMaxSize().background(fermaColors.background), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                FermaJournalHeader(
                    listState = listState,
                    title = stringResource(R.string.warehouse_cards_feed),
                    query = search,
                    onQueryChange = { search = it },
                    searchPlaceholder = "Поиск корма…",
                    actionDescription = "Фильтры",
                    onActionClick = { filters = true },
                    actionContainerColor = if (hasFilters) FeedKind.Own.surface else FeedFieldBg,
                    actionContentColor = if (hasFilters) FeedGreen else FeedInk
                ) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(22.dp))
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(if (visible.isEmpty()) 12.dp else journalDayGap)
                ) {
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
                    journalDayItems(days, cardSpacing = 12.dp) { _, _, batch ->
                        FeedStockCard(batch, animals, herdSizes) { vm.open(FeedAction.DETAILS, batch) }
                    }
                }
            }
            if (!ui.archived) {
                Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 10.dp)
                    .size(48.dp).clip(FeedShape).background(FeedGreen)
                    .clickable(enabled = !vm.busy, role = androidx.compose.ui.semantics.Role.Button) {
                        vm.open(FeedAction.RECIPE)
                    }, Alignment.Center) {
                    Icon(Icons.Outlined.Add, "Добавить корм", tint = fermaColors.onAccent)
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

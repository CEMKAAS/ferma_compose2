package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_4
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_2
import com.zaroslikov.desing.theme.orang_4
import com.zaroslikov.desing.theme.orang_5
import com.zaroslikov.desing.theme.orang_9
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.red_12
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.desing.theme.red_3
import com.zaroslikov.desing.theme.red_4
import com.zaroslikov.desing.theme.red_5
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.AlertDialogStandard
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.BorderShowAllButton
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.desing.components.EmptyBookmark
import com.zaroslikov.desing.components.IconAndTextNew
import com.zaroslikov.desing.components.TextMiniCard
import com.zaroslikov.desing.components.TopAppBarBack
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.components.BaseSlider
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.elements.AdsCard
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingMinuteRefresh
import com.zaroslikov.fermacompose2.ui.warehouse.WarehouseViewModel
import com.zaroslikov.desing.theme.white
import io.appmetrica.analytics.AppMetrica

object WarehouseDestination : NavigationDestination {
    override val route = "warehouse"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarehouseScreen(
    navigateToStart: () -> Unit,
    navigateToEdit: (Long) -> Unit,
    navigateToAssistant: () -> Unit,
    navigateToCard: (WarehouseCard) -> Unit,
    viewModel: WarehouseViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recordCounts by viewModel.recordCounts.collectAsStateWithLifecycle()
    val calendar by viewModel.calendarPreview.collectAsStateWithLifecycle()
    RecyclingMinuteRefresh(viewModel::refreshRecycling)
    WarehouseDashboard(
        state, recordCounts, calendar, navigateToStart, navigateToEdit, navigateToAssistant, navigateToCard,
        onSave = { viewModel.onIntent(WarehouseIntent.ChangeCards(it)) },
        footerContent = {
            if (state.productList.isNotEmpty() || state.expensesList.isNotEmpty()) AdsCard()
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WarehouseDashboard(
    state: WarehouseState,
    records: WarehouseWidgetRecords,
    calendar: WarehouseCalendarPreview?,
    navigateToStart: () -> Unit,
    navigateToEdit: (Long) -> Unit,
    navigateToAssistant: () -> Unit,
    navigateToCard: (WarehouseCard) -> Unit,
    onSave: (WarehouseCardLayout) -> Unit,
    footerContent: @Composable () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var draft by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val editing = draft != null
    val canChangeLayout = !state.isLoading
    val showAssistant = !editing && !state.isLoading && !state.isArchive
    val layout = remember(draft, state.pendingCardCodes, state.settings.warehouseCardCodes) {
        draft?.let { WarehouseCardLayout.fromCodes(it) } ?: state.visibleLayout
    }
    val updateDraft: (WarehouseCardLayout) -> Unit = { draft = ArrayList(it.toCodes()) }

    BackHandler(enabled = editing) { draft = null }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = fermaColors.background,
        topBar = {
            if (editing) {
                var showPicker by rememberSaveable { mutableStateOf(false) }
                WarehouseEditHeader(
                    canChangeLayout = canChangeLayout,
                    onAdd = { showPicker = true },
                    onDone = {
                        onSave(layout)
                        draft = null
                    }
                )
                if (showPicker && canChangeLayout) {
                    WarehouseWidgetPicker(
                        available = WarehouseCard.defaultOrder - layout.cards.toSet(),
                        state = state,
                        records = records,
                        calendar = calendar,
                        onAdd = { card, size ->
                            updateDraft(layout.add(card, size))
                            showPicker = false
                        },
                        onDismiss = { showPicker = false },
                    )
                }
            } else {
                val compactTitle = LocalConfiguration.current.screenWidthDp < 360 ||
                    LocalDensity.current.fontScale >= 1.3f
                TopAppBarBack(
                    intRes = R.string.warehouse_screen_title,
                    scrollBehavior = scrollBehavior,
                    onNavigateBackClick = navigateToStart,
                    onSettingsClick = if (state.isLoading || state.isArchive) null else {
                        { navigateToEdit(state.idPT) }
                    },
                    settingsDescription = R.string.warehouse_project_settings,
                    additionalActions = {
                        if (canChangeLayout) {
                            IconButton(onClick = { updateDraft(layout) }) {
                                Icon(Icons.Outlined.Edit, stringResource(R.string.warehouse_cards_configure))
                            }
                        }
                    },
                    titleStyle = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (compactTitle) 17.sp else 22.sp,
                    )
                )
            }
        },
        floatingActionButton = {
            if (showAssistant) WarehouseAssistantButton(navigateToAssistant)
        }
    ) { innerPadding ->
        if (state.isLoading) {
            CircularProgress(Modifier.padding(innerPadding))
        } else {
            WarehouseCards(
                layout = layout,
                state = state,
                records = records,
                calendar = calendar,
                editing = editing,
                canChangeLayout = canChangeLayout,
                onStartEditing = { updateDraft(layout) },
                onOpenCard = navigateToCard,
                onLayoutChange = updateDraft,
                modifier = Modifier.padding(innerPadding)
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = 600.dp),
                footerContent = {
                    footerContent()
                    if (showAssistant) Spacer(Modifier.size(64.dp))
                },
            )
        }
    }
}

@Composable
private fun WarehouseEditHeader(
    canChangeLayout: Boolean,
    onAdd: () -> Unit,
    onDone: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(fermaColors.background)
            .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 600.dp)
            .heightIn(min = 64.dp).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.warehouse_cards_edit_title),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = WidgetInk,
        )
        IconButton(
            onClick = onAdd,
            enabled = canChangeLayout,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = WidgetMint, contentColor = WidgetAccent,
            ),
        ) {
            Icon(Icons.Default.Add, stringResource(R.string.warehouse_widget_add))
        }
        IconButton(
            onClick = onDone,
            enabled = canChangeLayout,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = WidgetAccent, contentColor = fermaColors.onAccent,
            ),
        ) {
            Icon(Icons.Default.Check, stringResource(R.string.warehouse_cards_done))
        }
    }
}

@Composable
private fun WarehouseAssistantButton(onClick: () -> Unit) {
    // В экспорт Figma входит свечение по 14 dp с каждой стороны кнопки.
    Image(
        painter = painterResource(R.drawable.warehouse_assistant_fab),
        contentDescription = stringResource(R.string.warehouse_assistant_button),
        modifier = Modifier.size(56.dp).clickable(role = Role.Button, onClick = onClick)
            .requiredSize(84.dp),
    )
}

internal object WarehouseBalanceDestination {
    const val route = "warehouse_balance"
    const val cardArg = "card"
    val routeWithArgs = "$route/{${WarehouseDestination.itemIdArg}}/{$cardArg}"
}

@Composable
internal fun WarehouseBalanceScreen(
    card: WarehouseCard,
    navigateBack: () -> Unit,
    navigateToAnalysis: (Triple<Long, String, Suffix>) -> Unit,
    viewModel: WarehouseViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val titleRes = when (card) {
        WarehouseCard.PRODUCTION -> R.string.add_screen_title2
        WarehouseCard.FEED -> R.string.warehouse_screen_warehouse_foods
        WarehouseCard.GOODS -> R.string.warehouse_screen_products
        else -> error("Для карточки нет экрана остатков: ${card.code}")
    }

    RecyclingMinuteRefresh(viewModel::refreshRecycling)

    Scaffold(
        containerColor = fermaColors.background,
        topBar = { TopAppBarBack(intRes = titleRes, onNavigateBackClick = navigateBack) }
    ) { innerPadding ->
        if (state.isLoading) {
            CircularProgress(Modifier.padding(innerPadding))
        } else {
            Box(Modifier.padding(innerPadding)) {
                when (card) {
                    WarehouseCard.PRODUCTION -> {
                        BalanceList(
                            items = state.productList,
                            showAll = state.isShowAllProduct,
                            onShowAll = { viewModel.onIntent(WarehouseIntent.ShowAllProductClicked(it)) },
                            onItemClick = {
                                navigateToAnalysis(Triple(state.idPT, it.title, it.suffix))
                                AppMetrica.reportEvent("Переход в полный анализ продукта со склада")
                            }
                        )
                    }
                    WarehouseCard.FEED -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "feed_summary") { WarehouseFeedSummaryCard(state.feedSummary) }
                            if (state.foodList.isEmpty()) {
                                item(key = "feed_empty") { EmptyBalance(Modifier.padding(vertical = 24.dp)) }
                            }
                            items(state.foodList, key = { it.id }) { item ->
                                SliderFood(
                                    title = item.title,
                                    daysEnd = item.daysEnd,
                                    price = item.price,
                                    currency = item.currency,
                                    weightAll = item.weightAll,
                                    weightSuffix = item.weightSuffix,
                                    percentFloat = item.percentFloat,
                                    onWriteOffClick = if (state.isArchive) null else {
                                        { viewModel.onIntent(WarehouseIntent.OpenWarningWriteOffAlterDialogClicked(item.id)) }
                                    }
                                )
                            }
                        }
                    }
                    WarehouseCard.GOODS -> BalanceList(
                        items = state.expensesList,
                        showAll = state.isShowAllExpenses,
                        onShowAll = { viewModel.onIntent(WarehouseIntent.ShowAllExpensesClicked(it)) },
                    )
                    else -> Unit
                }
            }
        }

        if (card == WarehouseCard.FEED && state.isOpenWarningWriteOffAlterDialog) {
            WarningWriteOffAlterDialog(
                currentFoodOnWriteOff = state.currentFoodOnWriteOff,
                onDismissRequest = { viewModel.onIntent(WarehouseIntent.OpenWarningWriteOffAlterDialogClicked(null)) },
                onClick = { viewModel.onIntent(WarehouseIntent.FoodOnWriteOffChange) }
            )
        }
    }
}

@Composable
private fun BalanceList(
    items: List<WarehouseItem>,
    showAll: Boolean,
    onShowAll: (Boolean) -> Unit,
    onItemClick: ((WarehouseItem) -> Unit)? = null
) {
    val inStock = remember(items) { items.filter { it.visibleByDefault } }
    val visibleItems = if (showAll) items else inStock
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.warehouse_balance_visible_count, visibleItems.size.formatNumber()),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = fermaColors.secondaryText
            )
            if (inStock.size < items.size) {
                IconToggleButton(checked = showAll, onCheckedChange = onShowAll) {
                    Icon(
                        painter = painterResource(
                            if (showAll) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                        ),
                        contentDescription = stringResource(
                            if (showAll) R.string.warehouse_balance_hide_nonpositive
                            else R.string.warehouse_balance_show_nonpositive
                        ),
                        tint = fermaColors.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        when {
            items.isEmpty() -> EmptyBalance()
            visibleItems.isEmpty() -> Text(
                text = stringResource(R.string.warehouse_balance_no_positive),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = fermaColors.secondaryText,
                textAlign = TextAlign.Center
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleItems) { item ->
                    WarehouseBalanceRow(item, onItemClick?.let { { it(item) } })
                }
            }
        }
    }
}

@Composable
private fun WarehouseBalanceRow(item: WarehouseItem, onClick: (() -> Unit)?) {
    val (textColor, backgroundColor, borderColor) = when (item.countOfWarehouse) {
        CountOfWarehouse.Have -> Triple(fermaColors.text, fermaColors.card, fermaColors.border)
        CountOfWarehouse.Zero -> Triple(fermaColors.foreground(marengo), fermaColors.control, fermaColors.border)
        CountOfWarehouse.Minus -> Triple(fermaColors.foreground(red_14), fermaColors.container(red_11), fermaColors.container(red_12))
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val unit = stringResource(item.suffix.toResId())
        Column(Modifier.weight(1.8f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                fontWeight = FontWeight.Medium
            )
            item.receipt?.let { receipt ->
                Text(
                    stringResource(R.string.warehouse_purchase_receipt, receipt.id, receipt.date,
                        receipt.cost.formatNumber(), stringResource(receipt.currency.toResId())),
                    style = MaterialTheme.typography.bodySmall, color = textColor
                )
            }
            if (item.reserved > 0) {
                Text(
                    stringResource(R.string.warehouse_feed_reserved, item.reserved.formatNumber(), unit),
                    style = MaterialTheme.typography.labelMedium, color = fermaColors.foreground(green_2)
                )
            } else if (item.receipt?.feedLink == PurchaseFeedLink.CLOSED) {
                Text(stringResource(R.string.purchase_feed_closed),
                    style = MaterialTheme.typography.bodySmall, color = textColor)
            }
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            if (item.reserved > 0 || item.receipt != null) {
                Text(stringResource(R.string.warehouse_balance_free),
                    style = MaterialTheme.typography.bodySmall, color = textColor)
            }
            Text(
                "${item.count.formatNumber()} $unit",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                color = textColor
            )
        }
    }
}

@Composable
private fun EmptyBalance(modifier: Modifier = Modifier) {
    EmptyBookmark(
        modifier = modifier,
        iconRes = R.drawable.icon_open_box,
        title = R.string.warehouse_screen_warehouse_empty,
        supportText = R.string.warehouse_screen_warehouse_empty_support_text,
        supportSecondText = R.string.warehouse_screen_warehouse_empty_support_second_text,
        iconColor = fermaColors.foreground(blue_4),
        backgroundColor = fermaColors.container(blue_3)
    )
}

@Composable
fun ProductCard(
    modifier: Modifier = Modifier,
    title: String,
    value: Double,
    suffix: Suffix,
    countOfWarehouse: CountOfWarehouse,
    onClick: (() -> Unit)? = null
) {
    val (colorText, containerColor, borderColor) = when (countOfWarehouse) {
        CountOfWarehouse.Have -> Triple(fermaColors.text, fermaColors.container(ghostly_white), fermaColors.container(ghostly_white))
        CountOfWarehouse.Zero -> Triple(fermaColors.inactive, fermaColors.control, fermaColors.border)
        CountOfWarehouse.Minus -> Triple(fermaColors.error, fermaColors.container(red_11), fermaColors.container(red_12))
    }
    CardFieldNew(
        modifier = modifier,
        padding = PaddingValues(12.dp),
        shape = RoundedCornerShape(8.dp),
        containerColor = containerColor,
        elevation = 2.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = text_14, color = colorText, modifier = Modifier.weight(1f))
            Text(
                "${value.formatNumber()} " + stringResource(suffix.toResId()),
                style = text_16,
                color = colorText,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}


@Composable
private fun SliderFood(
    title: String,
    daysEnd: Int?,
    price: Double,
    currency: Suffix,
    weightAll: Double,
    weightSuffix: Suffix,
    percentFloat: Float,
    onWriteOffClick: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = fermaColors.card),
        border = androidx.compose.foundation.BorderStroke(1.dp, fermaColors.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (onWriteOffClick == null) 14.dp else 4.dp)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = fermaColors.text
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconAndTextNew(
                        iconRes = R.drawable.weight_24dp_000000_fill0_wght400_grad0_opsz24,
                        valueString = "${weightAll.formatNumber()} " +
                                stringResource(weightSuffix.toResId()),
                        iconColor = fermaColors.foreground(blue_1),
                        iconSize = 14.dp,
                        textColor = fermaColors.secondaryText,
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                    if (price > 0) Text(
                        text = price.formatNumber() + " " + stringResource(currency.toResId()),
                        color = fermaColors.secondaryText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    IconAndTextNew(
                        iconRes = R.drawable.baseline_access_time_24,
                        valueString = feedForecastLabel(daysEnd, R.string.warehouse_feed_consumption_not_set),
                        iconColor = fermaColors.purple,
                        iconSize = 14.dp,
                        textColor = fermaColors.secondaryText,
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
                BaseSlider(
                    percentFloat = percentFloat,
                    color = when {
                        percentFloat > 0.45f -> fermaColors.foreground(green_6)
                        percentFloat < 0.45f && percentFloat > 0.25f -> fermaColors.foreground(orang_9)
                        else -> fermaColors.error
                    }
                )
            }
            onWriteOffClick?.let { writeOff ->
                IconButton(onClick = writeOff) {
                    Icon(
                        painter = painterResource(R.drawable.icon_trash),
                        contentDescription = stringResource(R.string.warehouse_screen_warehouse_food_write_off),
                        tint = fermaColors.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}


@Composable
fun <T> WarehouseSection(
    @StringRes titleRes: Int,
    @DrawableRes iconRes: Int,
    list: List<T>,
    iconColor: Color,
    backgroundMiniColor: Color,
    textColor: Color,
    borderColor: Color,
    isShowAllProduct: Boolean = false,
    onClick: ((Boolean) -> Unit)? = null,
    itemCard: @Composable (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    CardFieldNew {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(iconRes), contentDescription = null, tint = iconColor)
                    Text(stringResource(titleRes), style = text_16, color = fermaColors.text)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextMiniCard(
                        "${list.size} " +
                                stringResource(R.string.warehouse_screen_positions),
                        textColor = textColor,
                        backgroundColor = backgroundMiniColor
                    )
                    if (onClick != null)
                        Box(
                            Modifier
                                .background(color = fermaColors.control, shape = RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = { onClick(!isShowAllProduct) })
                                .padding(8.dp),
                        ) {
                            Icon(
                                modifier = Modifier
                                    .size(14.dp),
                                painter = painterResource(
                                    if (isShowAllProduct) R.drawable.ic_visibility_off
                                    else R.drawable.ic_visibility
                                ),
                                contentDescription = null,
                                tint = fermaColors.inactive
                            )
                        }
                }
            }
            Column(
                modifier = Modifier
                    .animateContentSize()
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (list.isNotEmpty())
                    for (i in list.indices) {
                        itemCard(list[i])
                        if (i == 3 && !expanded)
                            break
                    }
                else
                    if (onClick != null)
                        EmptyList(onClick = { onClick(true) })
            }
        }
        AnimatedVisibility(
            visible = list.size > 4
        ) {
            Column {
                Spacer(Modifier.padding(vertical = 8.dp))
                BorderShowAllButton(
                    listSize = list.size,
                    textColor = textColor,
                    borderColor = borderColor,
                    isShowMore = expanded
                ) { expanded = !expanded }
            }
        }
    }
}

@Composable
private fun EmptyList(onClick: () -> Unit) {
    BorderCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(16.dp),
        onClick = onClick
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                stringResource(R.string.warehouse_screen_warehouse_item_empty_list),
                style = text_14,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                color = fermaColors.secondaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.warehouse_screen_warehouse_item_empty_list_text),
                style = text_12,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp,
                color = fermaColors.inactive,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}


@Composable
private fun WarningWriteOffAlterDialog(
    currentFoodOnWriteOff: FoodListUi?,
    onDismissRequest: () -> Unit, onClick: () -> Unit
) {
    AlertDialogStandard(
        titleRes = R.string.warehouse_screen_warehouse_write_off_food,
        iconRes = R.drawable.baseline_edit_note_24,
        titleBackgroundColor = fermaColors.container(red_3),
        onDismissRequest = onDismissRequest,
        onClick = onClick,
        colors = listOf(red_4, red_5),
        textButtonRes = R.string.button_write_off
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.warehouse_screen_warehouse_write_off_food_text
                ),
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
            currentFoodOnWriteOff?.let {
                WarningFoodOnWriteOffCard(
                    title = it.title,
                    weightAll = it.weightAll,
                    weightSuffix = it.weightSuffix,
                    percentFloat = it.percentFloat
                )
            }
        }
    }
}

@Composable
fun WarningFoodOnWriteOffCard(
    title: String,
    weightAll: Double,
    weightSuffix: Suffix,
    percentFloat: Float
) {
    BorderCard(
        containerColor = fermaColors.container(orang_4),
        borderColor = fermaColors.container(orang_5),
        padding = PaddingValues(17.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = text_14,
                    color = fermaColors.text
                )
                TextMiniCard(
                    value = "${weightAll.formatNumber()} " +
                            stringResource(weightSuffix.toResId()),
                    textColor = white,
                    backgroundColor = orang_2
                )
            }
            BaseSlider(
                percentFloat = percentFloat,
                color = when {
                    percentFloat > 0.45f -> fermaColors.foreground(green_6)
                    percentFloat < 0.45f && percentFloat > 0.25f -> fermaColors.foreground(orang_9)
                    else -> fermaColors.error
                }
            )
        }
    }
}

@Composable
fun TextButtonWarehouse(
    onClick: () -> Unit,
    boolean: Boolean,
    title: String = "",
    @StringRes intRes: Int = R.string.support_text_count_warehouse_s
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.wrapContentHeight()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizontalDivider(
                thickness = 1.dp,
                modifier = Modifier.weight(1f) // линия слева занимает свободное место
            )
            Icon(
                painterResource(if (boolean) DesingR.drawable.icon_keyboard_arrow_up else DesingR.drawable.icon_keyboard_arrow_down),
                contentDescription = "Показать меню",
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Text(
                text = stringResource(intRes),
                textAlign = TextAlign.Center,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 10.dp)
            )
            HorizontalDivider(
                thickness = 1.dp,
                modifier = Modifier.weight(1f) // линия справа занимает свободное место
            )
        }
    }
}

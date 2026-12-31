package com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.supportUi.TypeProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.repository.WriteOffJournal
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.StockReservationWarning
import com.zaroslikov.fermacompose2.base.intent.TemplateIntent
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.fermacompose2.ui.elements.BrieflyCountCardNew
import com.zaroslikov.fermacompose2.ui.elements.DetailProductCardNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.PriceFields
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCountNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTitleSaleNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedWriteOffStatus
import com.zaroslikov.fermacompose2.ui.elements.WarehouseCountCard
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCategoryNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTemplate
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.TemplateEditorPicker
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyBottomSheetUniversal
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.DetailSectionBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EmptyState
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.InventoryBody
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDate
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.rememberJournalDays
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.WarningCard2
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.EntryBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BaseSectionScreen
import com.zaroslikov.desing.theme.violet_3
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.OutlinedWriteOffType
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDeleteBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDetailBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDisposeBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingProductsBrief
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingScreen
import androidx.compose.runtime.saveable.rememberSaveable
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.RecyclingEntryFields
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.WriteOffType

object WriteOffDestination : NavigationDestination {
    override val route = "WriteOff"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriteOffScreen(
    navigateToFirstScreen: () -> Unit,
    navigateToItemProject: (Pair<Long, Boolean>) -> Unit,
    viewModel: WriteOffViewModel = hiltViewModel()
) {

    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = state.ui.colors
    val primeColor = fermaColors.purple
    val priceSuffix = state.settings.currencySuffix
    val iconRes = state.ui.iconRes

    val eventFlow = viewModel.navigation
    LaunchedEffect(Unit) {
        eventFlow.collect { event ->
            when (event) {
                is UiEvent.Navigate -> navigateToItemProject(event.value to true)
                is UiEvent.NavigateBack -> navigateToFirstScreen()
            }
        }
    }

    BaseSectionScreen(
        page = Page.WRITE_OFF,
        state = state,
        onGroupModeClick = { viewModel.onIntent(WriteOffListIntent.GroupClicked(it)) },
        onSearchChanged = { viewModel.onIntent(WriteOffListIntent.SearchChanged(it)) },
        onAddProductClick = { viewModel.onIntent(WriteOffListIntent.OpenBottomSheetEntry(it)) },
        onQrCodeIntent = viewModel::onQrCodeIntent,
        onTemplateIntent = viewModel::onTemplateIntent,
        content = { innerPadding, listState ->

            WriteOffContainer(
                listState = listState,
                modifier = Modifier.modifierScreenLazy(innerPadding),
                state = state,
                onIntent = viewModel::onIntent
            )
            WriteOffEntrySheets(state, viewModel::onIntent, viewModel::onTemplateIntent)
            if (state.bottomSheetState.isOpenGroup)
                BrieflyBottomSheetWriteOff(
                    iconRes = iconRes,
                    color = primeColor,
                    state = state.detailNomenclatura.detail,
                    list = state.detailNomenclatura.productItems,
                    journal = state.journal,
                    recyclingTitles = state.recyclingItems.associate { it.recycling.id to it.title },
                    priceSuffix = priceSuffix,
                    isArchive = state.isArchive,
                    onDismissRequest = {
                        viewModel.onIntent(WriteOffListIntent.LoadDataForDetailNomenclatura(null))
                    },
                    onEditClick = {
                        viewModel.onIntent(
                            WriteOffListIntent.OpenBottomSheetEntry(true, it)
                        )
                    },
                    onDeleteClick = { viewModel.onIntent(WriteOffListIntent.OpenBottomSheetDelete(it)) },
                )
            if (state.bottomSheetState.isOpenDetail)
                WriteOffDetailBottomSheet(
                    state = state.productDetail,
                    journal = state.journal,
                    colors = colors,
                    isArchive = state.isArchive,
                    onIntent = viewModel::onIntent,
                    priceSuffix = state.settings.currencySuffix
                )
            if (state.bottomSheetState.isOpenProductDelete)
                WarningDeleteWriteOffBottomSheet(
                    state = state.productDetail,
                    color = fermaColors.foreground(colors.first()),
                    priceSuffix = priceSuffix,
                    onDismissRequest = {
                        viewModel.onIntent(WriteOffListIntent.OpenBottomSheetDelete(null))
                    },
                    onDeleteClick = { viewModel.onIntent(WriteOffListIntent.Delete) }
                )

            if (state.bottomSheetState.isOpenEntryInTemplate)
                WriteOffEnterInPatternBottomSheet(
                    colors = state.ui.colors,
                    state = state.currentProduct,
                    onIntent = viewModel::onIntent,
                    onDismissRequest = {
                        viewModel.onIntent(WriteOffListIntent.OpenTemplateBottomSheetClick(false))
                    },
                    onInsertClick = { viewModel.onIntent(WriteOffListIntent.Insert) },
                    onInsertAndScannerAgain = { viewModel.insertWriteOff(scanAgain = true) }
                )
        })
    StockReservationWarning(viewModel.stockEntry)
}

@Composable
internal fun WriteOffEntrySheets(
    state: WriteOffListState,
    onIntent: (WriteOffListIntent) -> Unit,
    onTemplateIntent: (TemplateIntent) -> Unit
) {
    val createBatch = rememberSaveable { mutableStateOf(false) }
    if (createBatch.value) {
        RecyclingScreen(startCreation = true, dismissLinked = { createBatch.value = false })
    }
    state.linkedBatchId?.let { id ->
        RecyclingScreen(
            linkedBatchId = id,
            dismissLinked = { onIntent(WriteOffListIntent.OpenRecyclingDetail(null)) }
        )
    }
    state.recyclingDetail()?.let { recycling ->
        if (state.isOpenRecyclingDelete)
            RecyclingDeleteBottomSheet(
                item = recycling,
                onDismissRequest = {
                    onIntent(WriteOffListIntent.OpenRecyclingDelete(false))
                },
                onDeleteClick = { onIntent(WriteOffListIntent.DeleteRecycling) },
                itemCard = {
                    RecyclingRawCards(
                        recycling = recycling,
                        color = fermaColors.purple,
                        priceSuffix = state.settings.currencySuffix
                    )
                }
            )
        else if (state.isOpenRecyclingDispose)
            RecyclingDisposeBottomSheet(
                item = recycling,
                onDismissRequest = {
                    onIntent(WriteOffListIntent.OpenRecyclingDispose(false))
                },
                onDisposeClick = { onIntent(WriteOffListIntent.DisposeRecycling) }
            )
        else
            RecyclingDetailBottomSheet(
                item = recycling,
                isArchive = state.isArchive,
                onCompleteClick = {
                    onIntent(WriteOffListIntent.CompleteRecyclingProduct(it))
                },
                onEditClick = {
                    onIntent(WriteOffListIntent.OpenRecyclingEdit(recycling.recycling.id))
                },
                onDeleteClick = {
                    onIntent(WriteOffListIntent.OpenRecyclingDelete(true))
                },
                onDisposeClick = {
                    onIntent(WriteOffListIntent.OpenRecyclingDispose(true))
                },
                onDismissRequest = {
                    onIntent(WriteOffListIntent.OpenRecyclingDetail(null))
                }
            )
    }
    if (state.bottomSheetState.isOpenEntry)
        WriteOffEntryBottomSheet(
            colors = state.ui.colors,
            state = state.currentProduct,
            onIntent = { intent ->
                if (intent is WriteOffListIntent.TypeClicked && intent.value == WriteOffType.RECYCLING) {
                    onIntent(WriteOffListIntent.OpenBottomSheetEntry(false))
                    createBatch.value = true
                } else onIntent(intent)
            },
            onTemplateIntent = onTemplateIntent
        )
}

@Composable
private fun WriteOffDetailBottomSheet(
    state: DomainWriteOffTable?,
    journal: WriteOffJournal,
    colors: List<Color>,
    isArchive: Boolean,
    onIntent: (WriteOffListIntent) -> Unit,
    priceSuffix: Suffix
) {
    state?.let {
        val monthText = stringResource(id = monthToResString(state.month))
        val date = dateBuilder(state.day, monthText, state.year)
        DetailSectionBottomSheet(
            title = state.title,
            count = state.count,
            countSuffix = state.countSuffix,
            price = state.price,
            priceAll = state.priceAll,
            priceSuffix = priceSuffix,
            category = state.category,
            productOrigin = state.productOrigin,
            date = date,
            note = state.note,
            statusWriteOff = state.status,
            isFeedWriteOff = state.id in journal.feedIds,
            animalCountId = state.animalCountId,
            iconColor = fermaColors.purple,
            boxColor = fermaColors.container(violet_3),
            colors = colors,
            isArchive = isArchive || journal.isFeedLinked(state.id),
            onUpdateClick = { onIntent(WriteOffListIntent.OpenBottomSheetEntry(true, state.id)) },
            onDeleteClick = { onIntent(WriteOffListIntent.OpenBottomSheetDelete(state.id)) },
            onDismissRequest = { onIntent(WriteOffListIntent.OpenBottomSheetDetail(null)) }
        )
    }
}

@Composable
private fun WarningDeleteWriteOffBottomSheet(
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    state: DomainWriteOffTable?,
    color: Color,
    priceSuffix: Suffix
) {
    WarningDeleteBottomSheet(
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick,
        titleRes = R.string.base_section_delete_write_off,
        supportRes = R.string.base_section_delete_support_write_off,
        textButtonRes = R.string.base_section_button_delete_write_off
    ) {
        state?.let { product ->
            DetailProductCardNew(
                title = product.title,
                count = product.count,
                suffix = product.countSuffix,
                price = product.priceAll ?: product.price,
                statusWriteOff = product.status,
                category = product.category,
                productOrigin = product.productOrigin,
                note = product.note,
                color = color,
                day = product.day,
                month = product.month,
                year = product.year,
                priceSuffix = priceSuffix,
                animalCountId = product.animalCountId,
                isArchive = true,
                isCardField = false,
            )
        }
    }
}

/** Строки сырья партии — такими же карточками, как в списке списаний. */
@Composable
private fun RecyclingRawCards(
    recycling: RecyclingItem,
    color: Color,
    priceSuffix: Suffix
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        recycling.ingredients.forEach { raw ->
            DetailProductCardNew(
                title = raw.title,
                count = raw.count,
                suffix = raw.countSuffix,
                price = raw.priceAll ?: raw.price,
                priceSuffix = priceSuffix,
                productOrigin = raw.productOrigin,
                statusWriteOff = raw.status,
                recyclingTitle = recycling.title,
                recyclingContent = { RecyclingProductsBrief(recycling) },
                category = raw.category,
                note = raw.note,
                color = color,
                day = raw.day,
                month = raw.month,
                year = raw.year,
                isArchive = true,
                isCardField = false,
            )
        }
    }
}

@Composable
internal fun WriteOffContainer(
    state: WriteOffListState,
    onIntent: (WriteOffListIntent) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState? = null
) {
    val recyclingById = state.recyclingItems.associateBy { it.recycling.id }
    val journal = state.journal
    val feedOnly = state.feedOnly
    val query = state.searchState.searchQuery
    val iconRes = state.ui.iconRes
    val color = fermaColors.purple
    InventoryBody(
        listState = listState,
        modifier = modifier,
        details = state.mainList.isGroupMode,
        itemList = state.mainList.items,
        searchList = state.searchState.searchResults,
        journalDays = rememberJournalDays(
            state.searchState.searchResults,
            filterKey = if (feedOnly || query.isNotBlank()) query to feedOnly else null,
            key = { it.id }
        ) { journalDate(it.year, it.month, it.day) },
        brieflyList = state.mainList.brieflyItems,
        searchBrieflyList = state.searchState.searchBrieflyResults,
        header = {
            FermaSegmentedButtons(
                options = listOf(
                    stringResource(R.string.write_off_filter_all),
                    stringResource(R.string.write_off_type_feed)
                ),
                selectedIndex = if (feedOnly) 1 else 0,
                onSelect = { onIntent(WriteOffListIntent.FeedOnly(it == 1)) }
            )
        },
        detailCard = { _, item ->
            val recycling = item.recyclingId?.let { recyclingById[it] }
            DetailProductCardNew(
                title = item.title,
                count = item.count,
                suffix = item.countSuffix,
                price = item.priceAll ?: item.price,
                priceSuffix = state.settings.currencySuffix,
                productOrigin = item.productOrigin,
                statusWriteOff = item.status,
                isFeedWriteOff = item.id in journal.feedIds,
                recyclingTitle = recycling?.title,
                recyclingContent = recycling?.let { { RecyclingProductsBrief(it) } },
                category = item.category,
                note = item.note,
                color = color,
                day = item.day,
                month = item.month,
                year = item.year,
                typeProduct = item.animalCountId?.let { TypeProduct.ANIMAL },
                animalCountId = item.animalCountId,
                isArchive = state.isArchive || journal.isFeedLinked(item.id),
                // Сырьё переработки открывает детали всей партии: статус, «Готово сейчас», удаление
                onClick = {
                    if (recycling != null) onIntent(WriteOffListIntent.OpenRecyclingDetail(recycling.recycling.id))
                    else onIntent(WriteOffListIntent.OpenBottomSheetDetail(item.id))
                },
                onEditClick = { onIntent(WriteOffListIntent.OpenBottomSheetEntry(true, item.id)) },
                onDeleteClick = { onIntent(WriteOffListIntent.OpenBottomSheetDelete(item.id)) },
            )
        },
        brieflyCard = { item ->
            BrieflyCountCardNew(
                modifier = Modifier,
                color = color,
                title = item.title,
                price = item.price,
                weight = item.weight,
                linear = item.linear,
                volume = item.volume,
                pieces = item.pieces,
                rowCount = item.rowCount,
                icon = iconRes,
                colorSecondary = fermaColors.container(violet_3),
                onClick = { onIntent(WriteOffListIntent.LoadDataForDetailNomenclatura(item.title)) })
        },
        detailEmptyState = if (feedOnly) EmptyState(
            title = R.string.write_off_feed_empty,
            message = R.string.write_off_feed_empty_message,
            icon = R.drawable.feed_bowl
        ) else EmptyState(
            title = R.string.message_no_data_title_write_off,
            message = R.string.message_no_data_message_write_off,
            support = if (state.isNotProduction) null else R.string.message_no_data_message_write_off_support,
            icon = iconRes
        ),
        iconColor = fermaColors.purple,
        backgroundColor = fermaColors.container(violet_3),
        isArchive = state.isArchive
    )
}


@Composable
private fun BrieflyBottomSheetWriteOff(
    @DrawableRes iconRes: Int,
    list: List<DomainWriteOffTable>,
    journal: WriteOffJournal,
    recyclingTitles: Map<Long, String>,
    state: BrieflyItem?,
    color: Color,
    isArchive: Boolean,
    priceSuffix: Suffix,
    onDismissRequest: () -> Unit,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
) {
    state?.let { currentBriefly ->
        BrieflyBottomSheetUniversal(
            list = list,
            title = currentBriefly.title,
            price = currentBriefly.price,
            weight = currentBriefly.weight,
            linear = currentBriefly.linear,
            volume = currentBriefly.volume,
            pieces = currentBriefly.pieces,
            iconRes = iconRes,
            onDismissRequest = onDismissRequest,
            itemCard = { product ->
                DetailProductCardNew(
                    isCardField = false,
                    count = product.count,
                    suffix = product.countSuffix,
                    price = product.priceAll ?: product.price,
                    category = product.category,
                    statusWriteOff = product.status,
                    isFeedWriteOff = product.id in journal.feedIds,
                    recyclingTitle = product.recyclingId?.let { recyclingTitles[it] },
                    note = product.note,
                    color = color,
                    day = product.day,
                    month = product.month,
                    year = product.year,
                    priceSuffix = priceSuffix,
                    animalCountId = product.animalCountId,
                    isArchive = isArchive || journal.isFeedLinked(product.id),
                    onDeleteClick = { onDeleteClick(product.id) },
                    onEditClick = { onEditClick(product.id) }
                )
            }
        )
    }
}


@Composable
internal fun WriteOffEntryBottomSheet(
    colors: List<Color>,
    state: WriteOffProductState,
    onIntent: (WriteOffListIntent) -> Unit,
    onTemplateIntent: (TemplateIntent) -> Unit
) {
    val product = state.product
    val errors = state.errors
    val isTemplate = state.template.isTemplate
    val template = state.template.activeField

    EntryBottomSheet(
        titleEntryRes = if (isTemplate) R.string.template_title_entry else R.string.write_off_screen_title_entry,
        titleEditRes = if (isTemplate) R.string.template_title_edit else R.string.write_off_screen_title_edit,
        isEntry = product.isEntry,
        enabledButton = errors.hasAnyError,
        colors = colors,
        onDismissRequest = {
            onIntent(
                WriteOffListIntent.OpenBottomSheetEntry(
                    isOpen = false,
                    isSaveStateForBottomSheet = product.isEntry
                )
            )
        },
        onSecondDismissRequest = { onIntent(WriteOffListIntent.OpenBottomSheetEntry(false)) },
        onInsertClick = {
            if (isTemplate) onTemplateIntent(TemplateIntent.InsertTemplate)
            else onIntent(WriteOffListIntent.Insert)
        },
        onUpdateClick = {
            if (isTemplate) onTemplateIntent(TemplateIntent.UpdateTemplate)
            else onIntent(WriteOffListIntent.Update)
        }
    ) {
        if (!product.isEntry && isTemplate)
            WarningCard2()
        if (isTemplate) {
            OutlinedTextTemplate(
                value = state.template.name,
                onValueChange = { onIntent(WriteOffListIntent.NameTemplateChanged(it)) },
                isError = errors.isErrorNameTemplate,
            )
            TemplateEditorPicker(
                fields = template,
                titleRes = R.string.template_ask_on_write_off,
                onTitleChange = { onIntent(WriteOffListIntent.TitleTemplateChanged(it)) },
                onCountChange = { onIntent(WriteOffListIntent.CountTemplateChanged(it)) },
                onSuffixChange = { onIntent(WriteOffListIntent.SuffixTemplateClicked(it)) },
                onPriceChange = { onIntent(WriteOffListIntent.PriceTemplateClicked(it)) },
                onCategoryChange = { onIntent(WriteOffListIntent.CategoryTemplateChanged(it)) },
                onWriteOffStatusChange = { onIntent(WriteOffListIntent.WriteOffStatusClicked(it)) },
                onDateChange = { onIntent(WriteOffListIntent.DateTemplateChanged(it)) },
                onNoteChange = { onIntent(WriteOffListIntent.NoteTemplateChanged(it)) },
                onMultiProjectChange = { onIntent(WriteOffListIntent.MultiProjectTemplateChanged(it)) },
            )
        }
        // Выбор переработки — только для новой записи: шаблоны и правка строки хранят одну строку
        // списания; при правке переработки тип не меняется, поле скрыто
        when {
            isTemplate && template.isWriteOffStatus -> Unit
            product.isRecycling && !product.isEntry -> Unit

            isTemplate || !product.isEntry -> OutlinedWriteOffStatus(
                value = product.status,
                onValueChange = { onIntent(WriteOffListIntent.StatusClicked(it)) },
            )

            else -> OutlinedWriteOffType(
                type = when {
                    product.isRecycling -> WriteOffType.RECYCLING
                    product.status -> WriteOffType.OWN_NEEDS
                    else -> WriteOffType.DISPOSAL
                },
                onValueChange = { onIntent(WriteOffListIntent.TypeClicked(it)) }
            )
        }
        if (product.isRecycling && !isTemplate) {
            RecyclingEntryFields(
                form = product.recycling,
                date = product.date,
                rawTitles = state.pickList.titles,
                productTitles = state.pickList.productTitles,
                onDateChange = { onIntent(WriteOffListIntent.DateClicked(it)) },
                onAddIngredient = { onIntent(WriteOffListIntent.RecyclingAddIngredient) },
                onRemoveIngredient = { onIntent(WriteOffListIntent.RecyclingRemoveIngredient(it)) },
                onIngredientChoice = { key, item ->
                    onIntent(
                        WriteOffListIntent.RecyclingIngredientChoice(
                            key, item.title, item.suffix, item.productOrigin
                        )
                    )
                },
                onIngredientCountChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingIngredientCount(key, value))
                },
                onAddProduct = { onIntent(WriteOffListIntent.RecyclingAddProduct) },
                onRemoveProduct = { onIntent(WriteOffListIntent.RecyclingRemoveProduct(it)) },
                onProductTitleChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductTitle(key, value))
                },
                onProductTitleChoice = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductTitleAndSuffix(key, value.first, value.second))
                },
                onProductCountChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductCount(key, value))
                },
                onProductSuffixChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductSuffix(key, value))
                },
                onProductReadyModeChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductReadyMode(key, value))
                },
                onProductHoursChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductHours(key, value))
                },
                onProductMinutesChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductMinutes(key, value))
                },
                onProductReadyDateChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductReadyDate(key, value))
                },
                onProductReadyTimeChange = { key, value ->
                    onIntent(WriteOffListIntent.RecyclingProductReadyTime(key, value))
                },
                onStartTimeChange = { onIntent(WriteOffListIntent.RecyclingStartTime(it)) },
            )
            OutlinedTextNoteNew(
                value = product.note,
                onValueChange = { onIntent(WriteOffListIntent.NoteChanged(it)) }
            )
            return@EntryBottomSheet
        }
        Log.i("write_off", "hasIndicator = ${!product.hasIndicators} ")
        Log.i("write_off", "isTitle = ${!template.isTitle} ")
        if (!isTemplate || !template.isTitle) {
            OutlinedTextTitleSaleNew(
                value = product.title,
                onValueChoice = {
                    onIntent(WriteOffListIntent.TitleAndSuffix(it.title, it.suffix, it.productOrigin))
                },
                productOrigin = product.productOrigin,
                titleList = state.pickList.titles,
                isErrorTitle = state.errors.isErrorTitle,
                isErrorSlash = state.errors.isErrorSlash,
                intResSup = R.string.support_text_price_write_product,
                isMore = true,
                readOnly = true,
                enabled = !product.hasIndicators,
                isNecessarily = !template.isTitle
            )
        }
        OutlinedTextCountNew(
            value = if (isTemplate && template.isCount) null else product.count,
            onValueChange = {
                onIntent(WriteOffListIntent.CountChanged(it))
            },
            suffix = if (isTemplate && template.isSuffix) null else product.countSuffix,
            onSuffixChange = if (isTemplate) {
                { suffix -> onIntent(WriteOffListIntent.SuffixClicked(suffix)) }
            } else null,
            suffixList = state.pickList.suffixList,
            isError = state.errors.isErrorCount,
            intResError = R.string.price_quantity_error,
            enabled = !product.hasIndicators,
            intResSup = R.string.support_text_count_product_write_off,

            isNecessarily = !isTemplate || !template.isCount
        )
        if (!product.hasIndicators && !isTemplate)
            WarehouseCountCard(
                title = product.title,
                warehouseList = state.pickList.warehouseList
            )
        if (!isTemplate || !template.isPrice) {
            PriceFields(
                price = product.price,
                priceAll = product.priceAll,
                isAutoPrice = product.isAutoPrice,
                count = if (template.isCount) "" else product.count,
                countSuffix = if (template.isSuffix) Suffix.NO else product.countSuffix,
                priceSuffix = product.priceSuffix,
                totalLabelRes = R.string.write_off_amount,
                onPriceChange = { value, perUnit -> onIntent(WriteOffListIntent.PriceChanged(value, perUnit)) },
                enabled = !template.isPrice
            )
        }
        if (!isTemplate || !template.isCategory) {
            OutlinedTextCategoryNew(
                value = product.category,
                onValueChange = { onIntent(WriteOffListIntent.CategoryChanged(it)) },
                titleList = state.pickList.categories
            )
        }
        if (!product.hasIndicators && !isTemplate)
            OutlinedTextDateNew(
                value = product.date,
                onValueChange = {
                    onIntent(WriteOffListIntent.DateClicked(it))
                }
            )
        if (!isTemplate || !template.isNote) {
            OutlinedTextNoteNew(
                value = product.note,
                onValueChange = {
                    onIntent(WriteOffListIntent.NoteChanged(it))
                }
            )
        }
    }
}





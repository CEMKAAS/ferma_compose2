@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen

import com.zaroslikov.domain.repository.FeedState
import androidx.annotation.DrawableRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.supportUi.TypeProduct
import com.zaroslikov.desing.theme.alabaster
import com.zaroslikov.fermacompose2.base.intent.QrCodeIntent
import com.zaroslikov.fermacompose2.base.intent.TemplateIntent
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_8
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.green_g_1
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.fermacompose2.ui.elements.BrieflyCountCardNew
import com.zaroslikov.fermacompose2.ui.elements.DetailProductCardNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextAnimalNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCategoryNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCountNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTitleAddNew
import com.zaroslikov.fermacompose2.ui.elements.WarehouseCountCard
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedSwitch
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextTemplate
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.TemplateCard
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import com.zaroslikov.fermacompose2.ui.project.finance.category.WarningCard
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyBottomSheetUniversal
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.DetailSectionBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EmptyState
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.InventoryBody
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.EntryBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BaseSectionScreen
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDeleteBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDetailBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingInProgressBlock
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingProductDeleteBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingScreen
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.associateByAddId
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.inProgressOnlyGroups
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.rawText
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingRawLine
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingDisposeRawCards
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.hasInProgress
import io.appmetrica.analytics.AppMetrica

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddScreen(
    viewModel: AddViewModel = hiltViewModel(),
    navigateToFirstScreen: () -> Unit,
    navigateToItemProject: (Pair<Long, Boolean>) -> Unit,
    navigationToAnalysis: (Triple<Long, String, Suffix>) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle(FeedState())
    val idProject = state.idPT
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
        state = state,
        onGroupModeClick = { viewModel.onIntent(AddListIntent.GroupClicked(it)) },
        onSearchChanged = { viewModel.onIntent(AddListIntent.SearchChanged(it)) },
        onAddProductClick = { viewModel.onIntent(AddListIntent.OpenBottomSheetEntry(it)) },
        onQrCodeIntent = viewModel::onQrCodeIntent,
        onTemplateIntent = viewModel::onTemplateIntent,
        content = { innerPadding ->
            AddContainer2(
                feed = feed,
                modifier = Modifier
                    .modifierScreenLazy(innerPadding),
                iconRes = state.ui.iconRes,
                itemList = state.mainList.items,
                searchList = state.searchState.searchResults,
                brieflyList = state.mainList.brieflyItems,
                details = state.mainList.isGroupMode,
                searchBrieflyList = state.searchState.searchBrieflyResults,
                searchQuery = state.searchState.searchQuery,
                isArchive = state.isArchive,
                onDetailsCardClick = { viewModel.onIntent(AddListIntent.OpenBottomSheetDetail(it)) },
                onEditClick = {
                    viewModel.onIntent(
                        AddListIntent.OpenBottomSheetEntry(true, it)
                    )
                },
                onDeleteClick = { viewModel.onIntent(AddListIntent.OpenBottomSheetDelete(it)) },
                onDetailsClick = {
                    viewModel.onIntent(
                        AddListIntent.LoadDataForDetailNomenclatura(it)
                    )
                },
                recyclingItems = state.recyclingItems,
                onRecyclingClick = { id, productId ->
                    viewModel.onIntent(AddListIntent.OpenRecyclingDetail(id, productId))
                }
            )
            state.linkedBatchId?.let { id ->
                RecyclingScreen(
                    linkedBatchId = id,
                    dismissLinked = { viewModel.onIntent(AddListIntent.OpenRecyclingDetail(null)) }
                )
            }
            state.recyclingDetail()?.let { recycling ->
                val productId = state.recyclingDetailProductId
                if (state.isOpenRecyclingDelete && productId != null)
                    RecyclingProductDeleteBottomSheet(
                        item = recycling,
                        productId = productId,
                        onDismissRequest = {
                            viewModel.onIntent(AddListIntent.OpenRecyclingDelete(false))
                        },
                        onDeleteClick = { viewModel.onIntent(AddListIntent.DeleteRecycling) }
                    )
                else if (state.isOpenRecyclingDelete)
                    RecyclingDeleteBottomSheet(
                        item = recycling,
                        onDismissRequest = {
                            viewModel.onIntent(AddListIntent.OpenRecyclingDelete(false))
                        },
                        onDeleteClick = { viewModel.onIntent(AddListIntent.DeleteRecycling) }
                    )
                else
                    RecyclingDetailBottomSheet(
                        item = recycling,
                        isArchive = state.isArchive,
                        productId = state.recyclingDetailProductId,
                        onCompleteClick = {
                            viewModel.onIntent(AddListIntent.CompleteRecyclingProduct(it))
                        },
                        onDeleteClick = { viewModel.onIntent(AddListIntent.OpenRecyclingDelete(true)) },
                        onDisposeClick = null,
                        onDismissRequest = { viewModel.onIntent(AddListIntent.OpenRecyclingDetail(null)) }
                    )
            }
            if (state.bottomSheetState.isOpenEntry)
                AddEntryBottomSheet(
                    state = state.currentProduct,
                    colors = state.ui.colors,
                    onIntent = viewModel::onIntent,
                    onTemplateIntent = viewModel::onTemplateIntent
                )
            if (state.bottomSheetState.isOpenGroup)
                BrieflyBottomSheetAdd(
                    iconRes = state.ui.iconRes,
                    list = state.detailNomenclatura.productItems,
                    recyclingItems = state.recyclingItems,
                    onRecyclingClick = { id, productId ->
                        viewModel.onIntent(AddListIntent.OpenBottomSheetGroup(false))
                        viewModel.onIntent(AddListIntent.OpenRecyclingDetail(id, productId))
                    },
                    state = state.detailNomenclatura.detail,
                    onDismissRequest = { viewModel.onIntent(AddListIntent.OpenBottomSheetGroup(false)) },
                    onEditClick = {
                        viewModel.onIntent(
                            AddListIntent.OpenBottomSheetEntry(true, it)
                        )
                    },
                    isArchive = state.isArchive,
                    onDeleteClick = { viewModel.onIntent(AddListIntent.OpenBottomSheetDelete(it)) },
                    onAnalysisClick = {
                        navigationToAnalysis(Triple(idProject, it.first, it.second))
                        AppMetrica.reportEvent("Переход в полный анализ продукта")
                    }
                )
            if (state.bottomSheetState.isOpenDetail)
                AddDetailBottomSheet(
                    state = state.productDetail,
                    recycling = state.productDetail?.let { product ->
                        state.recyclingItems.firstOrNull { item ->
                            item.products.any { it.product.addId == product.id }
                        }
                    },
                    colors = state.ui.colors,
                    onIntent = viewModel::onIntent,
                    isArchive = state.isArchive
                )
            if (state.bottomSheetState.isOpenProductDelete)
                WarningDeleteAddBottomSheet(
                    onDismissRequest = { viewModel.onIntent(AddListIntent.OpenBottomSheetDelete(null)) },
                    onDeleteClick = { viewModel.onIntent(AddListIntent.Delete) },
                    state = state.productDetail,
                    recycling = state.productDetail?.let { product ->
                        state.recyclingItems.associateByAddId()[product.id]
                    },
                )
            if (state.bottomSheetState.isOpenEntryInTemplate)
                EnterInPatternBottomSheet(
                    colors = state.ui.colors,
                    state = state.currentProduct,
                    onDismissRequest = {
                        viewModel.onIntent(AddListIntent.OpenTemplateBottomSheetClick(false))
                    },
                    onIntent = viewModel::onIntent,
                    onInsertClick = { viewModel.onIntent(AddListIntent.Insert) },
                    onInsertAndScannerAgain = {
                        viewModel.onIntent(AddListIntent.Insert)
                        viewModel.onQrCodeIntent(
                            QrCodeIntent.OpenScannerQrCodeBottomSheetClick(true)
                        )
                    }
                )
        }
    )
}

@Composable
private fun AddDetailBottomSheet(
    state: DomainAddItemDto2?,
    recycling: RecyclingItem?,
    colors: List<Color>,
    onIntent: (AddListIntent) -> Unit,
    isArchive: Boolean
) {
    state?.let {
        val monthText = stringResource(id = monthToResString(state.month))
        val date = dateBuilder(state.day, monthText, state.year)
        DetailSectionBottomSheet(
            title = state.title,
            count = state.count,
            countSuffix = state.countSuffix,
            category = state.category,
            date = date,
            animal = state.nameAnimal,
            note = state.note,
            recyclingRaw = recycling?.let {
                it.rawText() ?: stringResource(R.string.recycling_raw_disposed)
            },
            animalId = state.animalCountId,
            iconColor = green_shamrock,
            boxColor = alabaster,
            colors = colors,
            isArchive = isArchive,
            onUpdateClick = { onIntent(AddListIntent.OpenBottomSheetEntry(true, state.id)) },
            onDeleteClick = { onIntent(AddListIntent.OpenBottomSheetDelete(state.id)) },
            onDismissRequest = { onIntent(AddListIntent.OpenBottomSheetDetail(null)) },
        )
    }
}

@Composable
private fun WarningDeleteAddBottomSheet(
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    state: DomainAddItemDto2?,
    recycling: RecyclingItem? = null,
) {
    // Товар переработки: единственный — сырьё уйдёт в утиль, иначе удаляется только он
    val isSingleRecycled = recycling != null && recycling.products.size == 1
    WarningDeleteBottomSheet(
        supportRes = when {
            recycling == null -> R.string.base_section_delete_support_add
            isSingleRecycled -> R.string.recycling_delete_product_single_support
            else -> R.string.recycling_delete_product_support
        },
        textRes = when {
            recycling == null -> R.string.base_section_warning_text
            isSingleRecycled -> R.string.recycling_delete_product_single_warning_text
            else -> R.string.recycling_delete_product_warning_text
        },
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick
    ) {
        state?.let { product ->
            DetailProductCardNew(
                isCardField = false,
                title = product.title,
                count = product.count,
                suffix = product.countSuffix,
                category = product.category,
                note = product.note,
                animal = product.nameAnimal,
                color = green_shamrock,
                day = product.day,
                month = product.month,
                year = product.year,
                recyclingSource = recycling?.let { { RecyclingRawLine(it) } },
                isArchive = true
            )
        }
        if (isSingleRecycled && recycling.ingredients.isNotEmpty())
            RecyclingDisposeRawCards(recycling)
    }
}

@Composable
fun WarningDeleteTemplateBottomSheet(
    @DrawableRes iconRes: Int,
    iconColor: Color,
    iconBorderColor: Color,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    templateItem: TemplateItem?,
) {
    WarningDeleteBottomSheet(
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick
    ) {
        templateItem?.let { template ->
            TemplateCard(
                iconRes = iconRes,
                title = template.name,
                value = template.description.ifBlank { null },
                pin = template.isPinned,
                iconColor = iconColor,
                iconBorderColor = iconBorderColor,
                isMultiProject = template.isMultiProject
            )
        }
    }
}

@Composable
fun AddContainer2(
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int,
    details: Boolean,
    isArchive: Boolean,
    itemList: List<DomainAddItemDto2>,
    searchList: List<DomainAddItemDto2>,
    brieflyList: List<BrieflyItem>,
    searchBrieflyList: List<BrieflyItem>,
    onDetailsCardClick: (Long) -> Unit,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
    onDetailsClick: (String) -> Unit,
    recyclingItems: List<RecyclingItem>,
    onRecyclingClick: (recyclingId: Long, productId: Long) -> Unit,
    searchQuery: String = "",
    feed: FeedState = FeedState(),
) {
    val recyclingByAddId = remember(recyclingItems) { recyclingItems.associateByAddId() }
    // В группировке товар в переработке показывается внутри своей группы; если на складе
    // такого товара ещё нет — для него заводится своя группа (первой, как и в общем списке)
    val recyclingGroups = remember(recyclingItems, brieflyList) {
        recyclingItems.inProgressOnlyGroups(brieflyList)
    }
    val query = searchQuery.trim().lowercase()
    val batches = remember(feed.batches, query) {
        feed.batches.filter { batch ->
            batch.legacyId == null && (batch.name.contains(query, ignoreCase = true) ||
                batch.ingredients.any { it.input.key.title.contains(query, ignoreCase = true) })
        }.sortedByDescending { it.created }
    }
    InventoryBody(
        modifier = modifier,
        itemList = itemList,
        searchList = searchList,
        brieflyList = recyclingGroups + brieflyList,
        searchBrieflyList = recyclingGroups.filter { it.title.lowercase().contains(query) } +
                searchBrieflyList,
        detailCard = { index, item ->
            DetailProductCardNew(
                title = item.title,
                count = item.count,
                suffix = item.countSuffix,
                category = item.category,
                note = item.note,
                animal = item.nameAnimal,
                color = green_shamrock,
                day = item.day,
                month = item.month,
                year = item.year,
                typeProduct = item.animalCountId?.let { TypeProduct.KILL },
                recyclingSource = recyclingByAddId[item.id]?.let { { RecyclingRawLine(it) } },
                isArchive = isArchive,
                onClick = { onDetailsCardClick(item.id) },
                onEditClick = { onEditClick(item.id) },
                onDeleteClick = { onDeleteClick(item.id) },
            )
        },
        brieflyCard = { item ->
            BrieflyCountCardNew(
                modifier = Modifier,
                title = item.title,
                weight = item.weight,
                linear = item.linear,
                volume = item.volume,
                icon = iconRes,
                color = green_shamrock,
                colorSecondary = alabaster,
                onClick = { onDetailsClick(item.title) },
                price = item.price,
                pieces = item.pieces,
                rowCount = item.rowCount,
            )
        },
        detailEmptyState = EmptyState(
            title = R.string.message_no_data_title_add,
            message = R.string.message_no_data_message_add,
            icon = iconRes
        ),
        details = details,
        iconColor = green_shamrock,
        backgroundColor = green_g_1, isArchive = isArchive,
        header = if (batches.isEmpty() && (!details || !recyclingItems.hasInProgress())) null else {
            {
                androidx.compose.foundation.layout.Column {
                    if (details && recyclingItems.hasInProgress())
                        RecyclingInProgressBlock(items = recyclingItems, onClick = onRecyclingClick)
                    if (batches.isNotEmpty()) ProductionFeedCard(batches, feed.animals)
                }
            }
        }
    )
}

@Composable
fun BrieflyBottomSheetAdd(
    @DrawableRes iconRes: Int,
    list: List<DomainAddItemDto2>,
    recyclingItems: List<RecyclingItem> = emptyList(),
    onRecyclingClick: (recyclingId: Long, productId: Long) -> Unit = { _, _ -> },
    isArchive: Boolean,
    state: BrieflyItem?,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
    onDismissRequest: () -> Unit,
    onAnalysisClick: (Pair<String, Suffix>) -> Unit = {},
) {
    val recyclingByAddId = remember(recyclingItems) { recyclingItems.associateByAddId() }
    state?.let { currentBriefly ->
        BrieflyBottomSheetUniversal(
            list = list,
            iconRes = iconRes,
            title = currentBriefly.title,
            price = null,
            weight = currentBriefly.weight,
            linear = currentBriefly.linear,
            volume = currentBriefly.volume,
            pieces = currentBriefly.pieces,
            onDismissRequest = onDismissRequest,
            onAnalysisClick = { onAnalysisClick(currentBriefly.title to it) }, //TODO
            // Этот же товар, ещё не готовый в переработке, — сверху, как в общем списке
            header = if (!recyclingItems.hasInProgress { it.title == currentBriefly.title }) null else {
                {
                    RecyclingInProgressBlock(
                        items = recyclingItems,
                        filter = { it.title == currentBriefly.title },
                        inGroup = true,
                        onClick = onRecyclingClick
                    )
                }
            },
            itemCard = { product ->
                DetailProductCardNew(
                    modifier = Modifier,
                    isCardField = false,
                    count = product.count,
                    suffix = product.countSuffix,
                    category = product.category,
                    note = product.note,
                    animal = product.nameAnimal,
                    color = green_shamrock,
                    day = product.day,
                    month = product.month,
                    year = product.year,
                    recyclingSource = recyclingByAddId[product.id]?.let { { RecyclingRawLine(it) } },
                    isArchive = isArchive,
                    onDeleteClick = { onDeleteClick(product.id) },
                    onEditClick = { onEditClick(product.id) },
                    onClick = { }
                )
            })
    }
}

@Composable
fun AddEntryBottomSheet(
    state: AddProductState,
    colors: List<Color>,
    onIntent: (AddListIntent) -> Unit,
    onTemplateIntent: (TemplateIntent) -> Unit
) {
    val template = state.template.activeField
    val product = state.product
    val errors = state.errors
    val isTemplate = state.template.isTemplate

    EntryBottomSheet(
        titleEntryRes = if (isTemplate) R.string.template_title_entry else R.string.add_screen_title_entry,
        titleEditRes = if (isTemplate) R.string.template_title_edit else R.string.add_screen_title_edit,
        isEntry = product.isEntry,
        enabledButton = errors.hasAnyError,
        colors = colors,
        onDismissRequest = {
            onIntent(
                AddListIntent.OpenBottomSheetEntry(
                    isOpen = false,
                    isSaveStateForBottomSheet = product.isEntry
                )
            )
        },
        onSecondDismissRequest = {
            onIntent(AddListIntent.OpenBottomSheetEntry(false))
        },
        onInsertClick = {
            if (isTemplate) onTemplateIntent(TemplateIntent.InsertTemplate)
            else onIntent(AddListIntent.Insert)
        },
        onUpdateClick = {
            if (isTemplate) onTemplateIntent(TemplateIntent.UpdateTemplate)
            else onIntent(AddListIntent.Update)
        },
    ) {
        if (!product.isEntry && isTemplate)
            WarningCard2()
        if (isTemplate)
            OutlinedTextTemplate(
                value = state.template.name,
                onValueChange = { onIntent(AddListIntent.NameTemplateChanged(it)) },
                isError = errors.isErrorNameTemplate,
            )
        OutlinedTextTitleAddNew(
            value = product.title,
            onValueChange = { onIntent(AddListIntent.TitleChanged(it)) },
            onValueChangeSuffix = { onIntent(AddListIntent.TitleAndSuffix(it)) },
            titleList = state.pickList.titles,
            isErrorTitle = errors.isErrorTitle,
            isErrorSlash = errors.isErrorSlash,
            drawableRes = R.drawable.icon_add_product,

            isShowSwitch = isTemplate,
            checked = template.isTitle,
            isNecessarily = !isTemplate || !template.isTitle,
            onCheckedChange = { onIntent(AddListIntent.TitleTemplateChanged(it)) },
        )
        OutlinedTextCountNew(
            value = product.count,
            onValueChange = {
                onIntent(AddListIntent.CountChanged(it))
            },
            suffix = product.countSuffix,
            onSuffixChange = { onIntent(AddListIntent.SuffixClicked(it)) },
            isError = errors.isErrorCount,
            intResSup = R.string.support_text_count_product,
            isNecessarily = !isTemplate || !template.isCount,

            isShowSwitchForValue = isTemplate,
            checkedForValue = template.isCount,
            onCheckedForValueChange = { onIntent(AddListIntent.CountTemplateChanged(it)) },

            isShowSwitchForSuffix = isTemplate,
            checkedForSuffix = template.isSuffix,
            onCheckedForSuffixChange = { onIntent(AddListIntent.SuffixTemplateClicked(it)) },

            )
        if (!product.hasIndicators && !isTemplate)
            WarehouseCountCard(
                title = product.title,
                warehouseList = state.pickList.warehouseList
            )
        OutlinedTextCategoryNew(
            value = product.category,
            onValueChange = { onIntent(AddListIntent.CategoryChanged(it)) },
            titleList = state.pickList.categories,
            isShowSwitch = isTemplate,
            checked = template.isCategory,
            onCheckedChange = { onIntent(AddListIntent.CategoryTemplateChanged(it)) },
        )
        if (!product.hasIndicators && !isTemplate)
            OutlinedTextDateNew(
                value = product.date,
                onValueChange = { onIntent(AddListIntent.Date(it)) }
            )
        if (isTemplate)
            OutlinedSwitch(
                checked = template.isDate,
                onCheckedChange = { onIntent(AddListIntent.DateTemplateChanged(it)) },
                leadingIconRes = DesingR.drawable.baseline_calendar_month_24,
                labelIntRes = R.string.outlined_text_current_date,
                supportingText = R.string.support_text_current_date,
            )
        // Товару из переработки животное не указывается — он получен из сырья
        if (!product.hasIndicators && !product.isRecycled && state.pickList.animals.isNotEmpty())
            OutlinedTextAnimalNew(
                value = product.animalName,
                onValueChange = { onIntent(AddListIntent.Animal(it)) },
                selectedAnimalIndex = product.selectedAnimalIndex,
                onClickClear = { onIntent(AddListIntent.AnimalClear(it)) },
                animalList = state.pickList.animals,
                enabledChecked = !template.isMultiProjectTemplate,
                isShowSwitch = isTemplate,
                checked = template.isAnimal,
                onCheckedChange = { onIntent(AddListIntent.AnimalTemplateChanged(it)) },
            )
        OutlinedTextNoteNew(
            value = product.note,
            onValueChange = { onIntent(AddListIntent.NoteChanged(it)) },
            isShowSwitch = isTemplate,
            checked = template.isNote,
            onCheckedChange = { onIntent(AddListIntent.NoteTemplateChanged(it)) },
        )
        if (isTemplate)
            OutlinedSwitch(
                checked = template.isMultiProjectTemplate,
                onCheckedChange = { onIntent(AddListIntent.MultiProjectTemplateChanged(it)) },
                supportingText = R.string.support_text_multi_project_template_add
            )
    }
}

@Composable
fun WarningCard2() {
    WarningCard(
        colorBackground = price_green_2,
        colorBorder = green_11,
        colorIcon = price_green,
        colorIconBackground = green_8,
        colorTitle = green_9,
        colorText = green_9,
        icon = R.drawable.outline_qr_code_24,
        title = R.string.warning_qr_code_card_title,
        text = R.string.warning_qr_code_card_title_support
    )
}

enum class Page {
    WRITE_OFF, SALE, ADD, EXPENSES, FEED, RECYCLING, ANIMAL
}

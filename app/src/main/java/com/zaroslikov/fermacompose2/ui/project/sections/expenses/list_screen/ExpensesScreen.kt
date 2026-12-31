@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen


import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.base.intent.QrCodeIntent
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.orang_1
import com.zaroslikov.desing.theme.orang_2
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.fermacompose2.supportFun.dateBuilder
import com.zaroslikov.fermacompose2.ui.elements.BrieflyCountCardNew
import com.zaroslikov.fermacompose2.ui.elements.DetailProductCardNew
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.supportFun.monthToResString
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyBottomSheetUniversal
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.DetailSectionBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EmptyState
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.InventoryBody
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.journalDate
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.rememberJournalDays
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BaseSectionScreen
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.PurchaseFeedLink

@Composable
private fun PurchaseFeedLink?.label() = when (this) {
    PurchaseFeedLink.RESERVED -> stringResource(R.string.purchase_reserved_for_feed)
    PurchaseFeedLink.CLOSED -> stringResource(R.string.purchase_feed_closed)
    null -> null
}

object ExpensesDestination : NavigationDestination {
    override val route = "expenses"
    override val titleRes = R.string.app_name
    const val itemIdArg = "itemId"
    val routeWithArgs = "$route/{$itemIdArg}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    navigateToFirstScreen: () -> Unit,
    navigateToItemProject: (Pair<Long, Boolean>) -> Unit,
    viewModel: ExpensesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = listOf(orang_1, orang_2)
    val primeColor = fermaColors.foreground(orang_1)
    val iconRes = R.drawable.icon_expenses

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
        page = Page.EXPENSES,
        state = state,
        onGroupModeClick = { viewModel.onIntent(ExpensesListIntent.GroupClicked(it)) },
        onSearchChanged = { viewModel.onIntent(ExpensesListIntent.SearchChanged(it)) },
        onAddProductClick = { viewModel.onIntent(ExpensesListIntent.OpenEntryBottomSheetByItem(it)) },
        onQrCodeIntent = viewModel::onQrCodeIntent,
        onTemplateIntent = viewModel::onTemplateIntent,
        content = { innerPadding, listState ->
            ExpensesContainer(
                listState = listState,
                modifier = Modifier
                    .modifierScreenLazy(innerPadding),
                color = primeColor,
                iconRes = iconRes,
                itemList = state.mainList.items,
                searchList = state.searchState.searchResults,
                searchQuery = state.searchState.searchQuery,
                brieflyList = state.mainList.brieflyItems,
                searchBrieflyList = state.searchState.searchBrieflyResults,
                priceSuffix = state.settings.currencySuffix,
                details = state.mainList.isGroupMode,
                isArchive = state.isArchive,
                onDetailsCardClick = {
                    viewModel.onIntent(ExpensesListIntent.OpenBottomSheetDetail(it))
                },
                onEditClick = {
                    viewModel.onIntent(ExpensesListIntent.OpenEntryBottomSheetByItem(true, it))
                },
                onDeleteClick = { viewModel.onIntent(ExpensesListIntent.OpenBottomSheetDelete(it)) },
                onDetailsClick = {
                    viewModel.onIntent(ExpensesListIntent.OpenBottomSheetGroup(it))
                }
            )
            if (state.bottomSheetState.isOpenEntry)
                ExpensesEntryBottomSheet(
                    colors = colors,
                    state = state.currentProduct,
                    onIntent = viewModel::onIntent,
                    onTemplateIntent = viewModel::onTemplateIntent
                )
            if (state.bottomSheetState.isOpenGroup)
                BrieflyBottomSheetExpenses(
                    color = primeColor,
                    iconRes = iconRes,
                    list = state.detailNomenclatura.productItems,
                    state = state.detailNomenclatura.detail,
                    priceSuffix = state.settings.currencySuffix,
                    isArchive = state.isArchive,
                    onDismissRequest = {
                        viewModel.onIntent(
                            ExpensesListIntent.OpenBottomSheetGroup(null)
                        )
                    },
                    onEditClick = {
                        viewModel.onIntent(
                            ExpensesListIntent.OpenEntryBottomSheetByItem(true, it)
                        )
                    },
                    onDeleteClick = { viewModel.onIntent(ExpensesListIntent.OpenBottomSheetDelete(it)) },
                )
            if (state.bottomSheetState.isOpenDetail)
                ExpensesDetailBottomSheet(
                    state = state.productDetail,
                    priceSuffix = state.settings.currencySuffix,
                    colors = colors,
                    onIntent = viewModel::onIntent,
                    isArchive = state.isArchive
                )
            if (state.bottomSheetState.isOpenProductDelete)
                WarningDeleteExpensesBottomSheet(
                    onDismissRequest = {
                        viewModel.onIntent(ExpensesListIntent.OpenBottomSheetDelete(null))
                    },
                    onDeleteClick = { viewModel.onIntent(ExpensesListIntent.Delete) },
                    state = state.productDetail,
                    color = fermaColors.foreground(colors.first()),
                    priceSuffix = state.settings.currencySuffix
                )

            if (state.bottomSheetState.isOpenEntryInTemplate)
                ExpensesEnterInPatternBottomSheet(
                    colors = state.ui.colors,
                    state = state.currentProduct,
                    onIntent = viewModel::onIntent,
                    onDismissRequest = {
                        viewModel.onIntent(ExpensesListIntent.OpenTemplateBottomSheetClick(false))
                    },
                    onInsertClick = { viewModel.onIntent(ExpensesListIntent.Insert) },
                    onInsertAndScannerAgain = {
                        viewModel.onIntent(ExpensesListIntent.Insert)
                        viewModel.onQrCodeIntent(QrCodeIntent.OpenScannerQrCodeBottomSheetClick(true))
                    }
                )
        })
}


@Composable
private fun ExpensesDetailBottomSheet(
    state: ExpensesTableUi?,
    priceSuffix: Suffix,
    colors: List<Color>,
    isArchive: Boolean,
    onIntent: (ExpensesListIntent) -> Unit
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
            date = date,
            note = state.note,
            food = state.food,
            purchaseFeedLabel = state.feedLink.label(),
            animalVaccinationId = state.animalVaccinationId,
            animalCountId = state.animalCountId,
            iconColor = fermaColors.foreground(orang_1),
            boxColor = fermaColors.container(orang_3),
            colors = colors,
            onUpdateClick = {
                onIntent(
                    ExpensesListIntent.OpenEntryBottomSheetByItem(
                        true,
                        state.id
                    )
                )
            },
            isArchive = isArchive || state.feedLink != null,
            onDeleteClick = { onIntent(ExpensesListIntent.OpenBottomSheetDelete(state.id)) },
            onDismissRequest = { onIntent(ExpensesListIntent.OpenBottomSheetDetail(null)) },
        )
    }
}


@Composable
private fun WarningDeleteExpensesBottomSheet(
    state: ExpensesTableUi?,
    color: Color,
    priceSuffix: Suffix,
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit
) {
    WarningDeleteBottomSheet(
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick,
        titleRes = R.string.base_section_delete_expenses,
        supportRes = R.string.base_section_delete_support_expenses,
        textButtonRes = R.string.base_section_button_delete_expenses
    ) {
        state?.let { product ->
            DetailProductCardNew(
                title = product.title,
                count = product.count,
                suffix = product.countSuffix,
                price = product.priceAll ?: product.price,
                priceSuffix = priceSuffix,
                category = product.category
                    ?: stringResource(R.string.support_text_no_category),
                note = product.note,
                color = color,
                day = product.day,
                month = product.month,
                year = product.year,
                food = product.food,
                typeProduct = product.typeProduct,
                animalCountId = product.animalCountId,
                animalVaccinationId = product.animalVaccinationId,
                isArchive = true,
                isCardField = false
            )
        }
    }
}

@Composable
fun ExpensesContainer(
    modifier: Modifier = Modifier,
    listState: LazyListState,
    @DrawableRes iconRes: Int,
    details: Boolean,
    color: Color = fermaColors.foreground(blue_1),
    priceSuffix: Suffix,
    itemList: List<ExpensesTableUi>,
    searchList: List<ExpensesTableUi>,
    searchQuery: String,
    brieflyList: List<BrieflyItem>,
    searchBrieflyList: List<BrieflyItem>,
    onDetailsCardClick: (Long) -> Unit,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
    onDetailsClick: (String) -> Unit,
    isArchive: Boolean
) {
    InventoryBody(
        listState = listState,
        modifier = modifier,
        itemList = itemList,
        searchList = searchList,
        journalDays = rememberJournalDays(searchList, searchQuery.ifBlank { null }, key = { it.id }) {
            journalDate(it.year, it.month, it.day)
        },
        brieflyList = brieflyList, searchBrieflyList = searchBrieflyList,
        detailCard = { index, item ->
            DetailProductCardNew(
                title = item.title,
                count = item.count,
                suffix = item.countSuffix,
                price = item.priceAll ?: item.price,
                priceSuffix = priceSuffix,
                category = item.category,
                note = item.note,
                color = color,
                day = item.day,
                month = item.month,
                year = item.year,
                food = item.food,
                purchaseFeedLabel = item.feedLink.label(),
                typeProduct = item.typeProduct,
                animalId = item.animalId,
                animalCountId = item.animalCountId,
                animalVaccinationId = item.animalVaccinationId,
                isArchive = isArchive || item.feedLink != null,
                onClick = { onDetailsCardClick(item.id) },
                onEditClick = { onEditClick(item.id) },
                onDeleteClick = { onDeleteClick(item.id) },
            )
        },
        brieflyCard = { item ->
            BrieflyCountCardNew(
                modifier = Modifier,
                color = color,
                colorSecondary = fermaColors.container(orang_3),
                icon = iconRes,
                title = item.title,
                price = item.price,
                weight = item.weight,
                linear = item.linear,
                volume = item.volume,
                pieces = item.pieces,
                rowCount = item.rowCount,
                onClick = { onDetailsClick(item.title) },
            )
        },
        detailEmptyState = EmptyState(
            title = R.string.message_no_data_title_expenses,
            message = R.string.message_no_data_message_expenses,
            icon = iconRes
        ),
        details = details,
        iconColor = fermaColors.foreground(orang_1),
        backgroundColor = fermaColors.container(orang_3), isArchive = isArchive
    )
}


@Composable
fun BrieflyBottomSheetExpenses(
    @DrawableRes iconRes: Int,
    list: List<ExpensesTableUi>,
    state: BrieflyItem?,
    color: Color = fermaColors.foreground(blue_1),
    priceSuffix: Suffix,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
    onDismissRequest: () -> Unit,
    isArchive: Boolean,
) {
    state?.let { currentBriefly ->
        BrieflyBottomSheetUniversal(
            list = list,
            iconRes = iconRes,
            title = currentBriefly.title,
            price = currentBriefly.price,
            weight = currentBriefly.weight,
            linear = currentBriefly.linear,
            volume = currentBriefly.volume,
            pieces = currentBriefly.pieces,
            onDismissRequest = onDismissRequest,
            itemCard = { product ->
                DetailProductCardNew(
                    isCardField = false,
                    count = product.count,
                    suffix = product.countSuffix,
                    price = product.priceAll ?: product.price,
                    priceSuffix = priceSuffix,
                    category = product.category,
                    note = product.note,
                    color = color,
                    day = product.day,
                    month = product.month,
                    year = product.year,
                    food = product.food,
                    purchaseFeedLabel = product.feedLink.label(),
                    typeProduct = product.typeProduct,
                    isArchive = isArchive || product.feedLink != null,
                    animalCountId = product.animalCountId,
                    animalVaccinationId = product.animalVaccinationId,
                    onDeleteClick = { onDeleteClick(product.id) },
                    onEditClick = { onEditClick(product.id) }
                )
            }
        )
    }
}

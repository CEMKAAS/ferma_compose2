@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.animal.group.GroupSexCountFields
import com.zaroslikov.desing.theme.animal_1
import com.zaroslikov.desing.theme.green_15
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toIndicationStatus
import com.zaroslikov.fermacompose2.ui.elements.AlertDialog.AlertDialogGroupToSolo
import com.zaroslikov.desing.components.CircularProgress
import com.zaroslikov.fermacompose2.ui.elements.FabMenu2
import com.zaroslikov.desing.components.TopAppBarBack
import com.zaroslikov.desing.components.modifierScreenLazy
import com.zaroslikov.fermacompose2.ui.elements.сompositions.WarningDeleteBottomSheet
import com.zaroslikov.fermacompose2.ui.navigation.NavigationDestination
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.AnimalCountCardNew
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.InventoryAnimalBody

object AnimalCountDestination : NavigationDestination {
    override val route = "animalCount"
    override val titleRes = R.string.app_name
    const val itemIdPT = "itemIdPT"
    const val itemId = "itemId"
    val routeWithArgs = "$route?$itemIdPT={$itemIdPT}&$itemId={$itemId}"
}

@Composable
fun AnimalCountScreen(
    navigateBack: () -> Unit,
    viewModel: AnimalCountViewModel = hiltViewModel()
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = R.string.count_screen_title

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBarBack(
                intRes = title,
                scrollBehavior = scrollBehavior,
                onNavigateBackClick = navigateBack
            )
        },
        floatingActionButton = {
            if (!state.isArchive)
                FabMenu2(
                    isListEmpty = state.countList.isNotEmpty(),
                    items = ANIMAL_COUNT_ACTIONS,
                    onClick = { viewModel.onIntent(AnimalCountIntent.DialogClicked(true, it)) }
                )
        }
    ) { innerPadding ->
        if (state.isLoading)
            CircularProgress(
                modifier = Modifier.padding(innerPadding),
            )
        else
            AnimalCountContainer2(
                modifier = Modifier.modifierScreenLazy(innerPadding),
                titleRes = title,
                currencyPriceSuffix = state.settings.currencySuffix,
                itemList = state.countList,
                isArchive = state.isArchive,
                onEditClick = {
                    viewModel.onIntent(
                        AnimalCountIntent.DialogClicked(true, item = it)
                    )
                },
                onDeleteClick = {
                    viewModel.onIntent(AnimalCountIntent.DeleteCountPressed(it))
                }
            )

        if (state.isOpenEntryBottomSheet) {
            // Обезличенная группа: сколько из уходящих или пришедших самок и самцов
            val sexContent: (@Composable () -> Unit)? = if (state.animal.group) {
                {
                    GroupSexCountFields(
                        females = state.currentProduct.femalesCount,
                        males = state.currentProduct.malesCount,
                        onFemalesChange = { viewModel.onIntent(AnimalCountIntent.FemalesCountChanged(it)) },
                        onMalesChange = { viewModel.onIntent(AnimalCountIntent.MalesCountChanged(it)) },
                        isError = state.currentProduct.error.isErrorSexCount,
                        infoRes = R.string.animal_group_sex_op_info,
                        errorRes = R.string.animal_group_sex_op_error
                    )
                }
            } else null
            when (state.currentProduct.version) {
                AnimalCountVersion.SALE ->
                    BottomSheetSaleAnimal(
                        sexContent = sexContent,
                        state = state.currentProduct,
                        onIntent = viewModel::onIntent,
                        countAllAnimal = state.countAnimal,
                        currencyPrice = state.settings.currencySuffix,
                    )

                AnimalCountVersion.EXPENSES ->
                    BottomSheetExpensesAnimal(
                        sexContent = sexContent,
                        state = state.currentProduct,
                        countAllAnimal = state.countAnimal,
                        countSuffix = state.countAnimalSuffix,
                        currencyPrice = state.settings.currencySuffix,
                        onIntent = viewModel::onIntent,
                    )

                AnimalCountVersion.KILL ->
                    BottomSheetKillAnimal(
                        sexContent = sexContent,
                        state = state.currentProduct,
                        onIntent = viewModel::onIntent,
                        countAnimalAll = state.countAnimal,
                        countSuffix = state.countAnimalSuffix,
                    )

                AnimalCountVersion.WRITE_OFF ->
                    BottomSheetWriteOffAnimal(
                        sexContent = sexContent,
                        state = state.currentProduct,
                        countAllAnimal = state.countAnimal,
                        countSuffix = state.countAnimalSuffix,
                        currencyPrice = state.settings.currencySuffix,
                        onIntent = viewModel::onIntent,
                    )

                AnimalCountVersion.ADD ->
                    BottomSheetAddAnimal(
                        sexContent = sexContent,
                        state = state.currentProduct,
                        countAllAnimal = state.countAnimal,
                        onIntent = viewModel::onIntent
                    )

                AnimalCountVersion.INCUBATOR ->
                    BottomSheetIncubatorAnimal(
                        state = state.currentProduct,
                        countAllAnimal = state.countAnimal,
                        countSuffix = state.countAnimalSuffix,
                        currencyPrice = state.settings.currencySuffix,
                        onIntent = viewModel::onIntent,
                    )

                AnimalCountVersion.TRANSFER_IN, AnimalCountVersion.TRANSFER_OUT,
                AnimalCountVersion.HERD_JOIN, AnimalCountVersion.HERD_LEAVE -> Unit
            }
        }
        if (state.openSoloDialog)
            AlertDialogGroupToSolo(
                sex = state.animal.sex,
                onUpdateSex = { viewModel.onIntent(AnimalCountIntent.SexClicked(it)) },
                onDismissRequest = {
                    viewModel.onIntent(
                        AnimalCountIntent.OpenSoloDialogClicked(
                            false
                        )
                    )
                },
                onSave = { viewModel.onIntent(AnimalCountIntent.SaveGroupPressed) }
            )
        if (state.openWarningDialog)
            WarningDeleteCountBottomSheet(
                statusWarningAnimalCount = state.statusWarningDialog,
                textWarning = state.textWarning,
                onDismissRequest = {
                    viewModel.onIntent(AnimalCountIntent.WarningEndDialogClicked(false))
                },
                onDeleteClick = {
                    viewModel.onIntent(AnimalCountIntent.WarningEndDialogClicked(true))
                }
            )
        /*AlertDialogWarningAnimal(
            textWarning = state.textWarning,
            onConfirmationClick = {
                viewModel.onIntent(
                    AnimalCountIntent.WarningEndDialogClicked(true)
                )
            },
            onDismissRequest = {
                viewModel.onIntent(
                    AnimalCountIntent.WarningEndDialogClicked(false)
                )
            }
        )*/
        /* if (state.isOpenBottomSheetDelete)
             WarningDeleteCountBottomSheet(
                 color = red_4,
                 state = state.deleteCount,
                 onDismissRequest = {
                     viewModel.onIntent(AnimalCountIntent.OpenBottomSheetDelete(null))
                 },
                 onDeleteClick = { viewModel.onIntent(AnimalCountIntent.DeleteCountPressed) },
             )*/
    }
}

@Composable
private fun AnimalCountContainer2(
    modifier: Modifier,
    @StringRes titleRes: Int,
    itemList: List<DomainAnimalCountPriceUi>,
    onEditClick: (DomainAnimalCountPriceUi) -> Unit,
    onDeleteClick: (Long) -> Unit,
    isArchive: Boolean,
    currencyPriceSuffix: Suffix,
) {
    Column(modifier = modifier) {
        InventoryAnimalBody(
            modifier = Modifier,
            itemList = itemList,
            titleRes2 = titleRes,
            titleRes = R.string.message_no_date_title_count,
            messageRes = R.string.message_no_date_message_count,
            iconRes = R.drawable.baseline_spoke_24,
            iconColor = fermaColors.foreground(animal_1),
            backgroundColor = fermaColors.container(green_15),
            isArchive = isArchive,
            detailCard = { item ->
                AnimalCountCardNew(
                    icon = item.version?.toDrawRes() ?: AnimalCountVersion.ADD.toDrawRes(),
                    colors = item.version?.toColorList() ?: AnimalCountVersion.ADD.toColorList(),
                    value = item.count,
                    suffix = item.suffix,
                    price = item.priceAll ?: item.price,
                    currencyPriceSuffix = currencyPriceSuffix,
                    date = item.date,
                    note = item.note,
                    // Transfer-записи только для чтения: их меняют операции группы
                    isArchive = isArchive || item.version?.isTransfer == true,
                    onEditClick = { onEditClick(item) },
                    onDeleteClick = { onDeleteClick(item.id) },
                    indicationStatus = item.version?.toIndicationStatus()
                        ?: AnimalCountVersion.ADD.toIndicationStatus(),
                    productKill = item.productKill,
                    femalesCount = item.femalesCount,
                    malesCount = item.malesCount
                )
            }
        )
    }
}

@Composable
private fun WarningDeleteCountBottomSheet(
    onDismissRequest: () -> Unit,
    onDeleteClick: () -> Unit,
    textWarning: Int,
    statusWarningAnimalCount: WarningAnimalCount
) {
    val (titleRes, supportRes, textButtonRes) = when (statusWarningAnimalCount) {
        WarningAnimalCount.DELETE, WarningAnimalCount.DELETE_MINUS, WarningAnimalCount.DELETE_MINUS_KILL, WarningAnimalCount.DELETE_KILL ->
            Triple(
                R.string.base_section_delete_count,
                R.string.base_section_delete_support_count,
                R.string.base_section_button_delete_count
            )

        else -> Triple(
            R.string.base_section_update_count,
            R.string.base_section_update_support_count,
            R.string.base_section_button_update_count
        )
    }
    WarningDeleteBottomSheet(
        onDismissRequest = onDismissRequest,
        onDeleteClick = onDeleteClick,
        titleRes = titleRes,
        supportRes = supportRes,
        textRes = textWarning,
        textButtonRes = textButtonRes
    ) {
    }
}
/** Действия со счётчиком животного или обезличенной группы. */
private val ANIMAL_COUNT_ACTIONS = listOf(
    AnimalCountVersion.KILL,
    AnimalCountVersion.EXPENSES,
    AnimalCountVersion.WRITE_OFF,
    AnimalCountVersion.SALE,
    AnimalCountVersion.ADD
)

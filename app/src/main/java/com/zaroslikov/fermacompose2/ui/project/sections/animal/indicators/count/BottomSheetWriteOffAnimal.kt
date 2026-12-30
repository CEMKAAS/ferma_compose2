@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toColorList
import com.zaroslikov.fermacompose2.supportFun.toDrawRes
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.elements.TextField.PriceFields
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCountAnimalNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedWriteOffStatus
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.EntryIndicationBottomSheet

@Composable
fun BottomSheetWriteOffAnimal(
    // Вместо поля количества (сборная группа: количество — по выбранным членам)
    countContent: (@Composable () -> Unit)? = null,
    // Под количеством: самки и самцы обезличенной группы
    sexContent: (@Composable () -> Unit)? = null,
    state: CountItem,
    countAllAnimal: String?,
    countSuffix: Suffix,
    onIntent: (AnimalCountIntent) -> Unit,
    currencyPrice: Suffix
) {
    EntryIndicationBottomSheet(
        iconRes = state.version.toDrawRes(),
        titleRes = state.version.toResId(),
        isEntry = state.isEntry,
        enabledButton = state.hasAnyError,
        colors = state.version.toColorList(),
        onDismissRequest = {
            onIntent(
                AnimalCountIntent.DialogClicked(
                    false,
                    isSaveStateForBottomSheet = state.isEntry,
                    version = state.version
                )
            )
        },
        onSecondDismissRequest = {
            onIntent(AnimalCountIntent.DialogClicked(false))
        },
        onInsertClick = { onIntent(AnimalCountIntent.InsertWriteOffPressed) },
        onUpdateClick = { onIntent(AnimalCountIntent.UpdateWriteOffPressed) }
    ) {
        OutlinedWriteOffStatus(
            value = state.writeOffStatus,
            onValueChange = { onIntent(AnimalCountIntent.StatusClicked(it)) },
        )
        if (countContent != null) countContent() else OutlinedTextCountAnimalNew(
            value = state.count,
            onValueChange = {
                onIntent(AnimalCountIntent.CountChanged(it))
            },
            isError = state.error.isErrorCount,
            isErrorCountZero = state.error.isErrorCountZero,
            countAnimal = countAllAnimal,
            suffix = countSuffix,
        )
        sexContent?.invoke()
        PriceFields(
            price = state.price,
            count = state.count,
            countSuffix = countSuffix,
            priceAll = state.priceAll,
            priceSuffix = currencyPrice,
            totalLabelRes = R.string.write_off_amount,
            isAutoPrice = state.isAutoCalculate,
            onPriceChange = { value, perUnit -> onIntent(AnimalCountIntent.PriceChanged(value, perUnit)) }
        )
        OutlinedTextDateNew(
            value = state.date,
            onValueChange = { onIntent(AnimalCountIntent.DateClicked(it)) },
        )
        OutlinedTextNoteNew(
            value = state.note,
            onValueChange = {
                onIntent(AnimalCountIntent.NoteChanged(it))
            }
        )
    }
}
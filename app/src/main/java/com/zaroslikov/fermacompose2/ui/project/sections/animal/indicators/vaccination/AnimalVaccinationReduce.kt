package com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination

import com.zaroslikov.fermacompose2.base.reduce.BaseReducer
import com.zaroslikov.desing.components.feature.calculatedTotal
import com.zaroslikov.desing.components.feature.isPriceAmount


class AnimalVaccinationReduce : BaseReducer<AnimalVaccinationState, AnimalVaccinationIntent>() {
    override fun reducer(
        state: AnimalVaccinationState,
        intent: AnimalVaccinationIntent
    ): AnimalVaccinationState {
        return when (intent) {
            is AnimalVaccinationIntent.RefreshEntryBottomSheetState -> state.updateEntryBottomSheet(
                intent.isOpen, intent.state, intent.isSaveStateForBottomSheet
            ).updateValid()


            is AnimalVaccinationIntent.OpenBottomSheetDelete -> state.updateOpenBottomSheetDelete(
                intent.value
            )

            is AnimalVaccinationIntent.VaccinationChanged ->
                state.updateVaccination(intent.value).updateValid()

            is AnimalVaccinationIntent.CountChanged ->
                state.updateCount(intent.value).updatePriceAll().updateValid()

            is AnimalVaccinationIntent.PriceChanged ->
                state.updatePrice(intent.value, intent.perUnit).updatePriceAll().updateValid()

            is AnimalVaccinationIntent.DateClicked -> state.updateDate(intent.value)
            is AnimalVaccinationIntent.DateNextClicked -> state.updateDateNext(intent.value)
            is AnimalVaccinationIntent.NoteChanged -> state.updateNote(intent.value)
            is AnimalVaccinationIntent.DateFactoryClicked -> state.updateIsDateFactory(intent.value)
            else -> state
        }
    }

    private fun AnimalVaccinationState.updateOpenBottomSheetDelete(id: Long?): AnimalVaccinationState {
        return if (id == null)
            copy(
                isOpenBottomSheetDelete = false,
                deleteVaccination  = null
            )
        else {
            val domain = vaccinationList.find { it.id == id }
            copy(
                isOpenBottomSheetDelete = domain?.let { true } ?: false,
                deleteVaccination = domain
                )
        }
    }

    private fun AnimalVaccinationState.updateValid(): AnimalVaccinationState {
        val baseValid =
            currentProduct.vaccination.isNotBlank() && (currentProduct.countVaccination.toIntOrNull() ?: 0) > 0 &&
                    (currentProduct.price.isBlank() || (currentProduct.price.isPriceAmount() &&
                            (!currentProduct.isAutoCalculate || currentProduct.priceAll.isPriceAmount())))
        return copy(
            currentProduct = currentProduct.copy(
                hasAnyError = baseValid
            )
        )
    }

    private fun AnimalVaccinationState.updateEntryBottomSheet(
        isOpenEntryBottomSheet: Boolean,
        vaccination: Vaccination,
        isSaveStateForBottomSheet: Boolean
    ): AnimalVaccinationState {
        return copy(
            isOpenDialog = isOpenEntryBottomSheet,
            currentProduct = vaccination,
            isSaveStateForBottomSheet = isSaveStateForBottomSheet
        )
    }

    private fun AnimalVaccinationState.updateVaccination(vaccination: String): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                vaccination = vaccination,
                error = currentProduct.error.copy(
                    isErrorVaccination = vaccination.isBlank()
                )
            )
        )
    }

    private fun AnimalVaccinationState.updateDate(date: String): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                date = date
            )
        )
    }

    private fun AnimalVaccinationState.updateDateNext(dateNext: String): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                nextDate = dateNext
            )
        )
    }

    private fun AnimalVaccinationState.updateNote(note: String): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                note = note
            )
        )
    }

    private fun AnimalVaccinationState.updateCount(count: String): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                countVaccination = count,
                error = currentProduct.error.copy(
                    isErrorCount = count.isBlank(),
                    isErrorCountZero = count.isNotBlank() && (count.toIntOrNull() ?: 0) <= 0,
                )
            )
        )
    }

    private fun AnimalVaccinationState.updatePrice(price: String, perUnit: Boolean) = copy(
        currentProduct = currentProduct.copy(
            price = price,
            isAutoCalculate = perUnit
        )
    )

    private fun AnimalVaccinationState.updatePriceAll() = copy(
        currentProduct = currentProduct.copy(
            priceAll = if (currentProduct.isAutoCalculate)
                calculatedTotal(currentProduct.price, currentProduct.countVaccination) else ""
        )
    )

    private fun AnimalVaccinationState.updateIsDateFactory(isDateFactory: Boolean): AnimalVaccinationState {
        return copy(
            currentProduct = currentProduct.copy(
                isDateFactory = isDateFactory,
            )
        )
    }
}

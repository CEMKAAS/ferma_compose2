package com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen

import android.provider.Settings
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalWithCount
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.fermacompose2.base.state.BaseError
import com.zaroslikov.fermacompose2.base.state.BaseProduct
import com.zaroslikov.fermacompose2.base.state.EntryNewState
import com.zaroslikov.fermacompose2.supportFun.dateToday
import com.zaroslikov.fermacompose2.ui.navigation.UiEvent

data class AnimalListState(
    val textSearch: String = "",
    val isArchive: Boolean = true,
    val isArchiveProject: Boolean = false,
    val idPT: Long = 0,
    val openBottomSheetEntry: Boolean = false,
    val isOpenBottomSheetDelete: Boolean = false,
    val currentAnimal: AnimalListUi = AnimalListUi(),
    val list: List<AnimalListUi> = emptyList(),
    val archiveList: List<AnimalListUi> = emptyList(),
    val searchList: List<AnimalListUi> = emptyList(),
    val searchArchiveList: List<AnimalListUi> = emptyList(),
    val isSaveStateForEntry: Boolean = false,
    val settings: DomainSettings = DomainSettings(),
    override val isLoading: Boolean = true,
    override val navigate: UiEvent? = null,
    override val isEntry: Boolean = true,
    override val currentProduct: AnimalEntryState2 = AnimalEntryState2(),
) : EntryNewState()

data class AnimalEntryState2(
    val itemId: Long = 0,
    val title: String = "",
    val type: String = "",
    val sex: Boolean = true,

    val isAnimalGroup: Boolean = false, // true group
    val count: String = "",
    val countSuffix: Suffix = Suffix.PIECES,

    val isAutoPrice: Boolean = false,
    val price: String = "",
    val priceAll: String = "",

    val isDateFactory: Boolean = true,
    val dateBorn: String = dateToday(),
    val dateFactory: String = dateToday(),

    val foodDay: String = "",
    val foodDaySuffix: Suffix = Suffix.GRAM_DAY,
    val note: String = "",

    val typeList: List<String> = emptyList(),
    val archive: Boolean = false,
    val itemIdPT: Long = 0,
    val error: ErrorEntryAnimal = ErrorEntryAnimal(),
    override val hasAnyError: Boolean = false,
    /**
     * Птенцы пришли из приложения «Инкубатор» — название закладки, из которой они
     * вывелись; `null` — форма заполняется руками. Решает, что первая запись численности
     * будет «через инкубатор» (`AnimalCountVersion.INCUBATOR`, как у своей закладки), и
     * попадает в её примечание.
     */
    val fromIncubator: String? = null,
    /** Иконка группы; форма её не показывает, а птенцы из «Инкубатора» приносят по виду. */
    val currentIcon: Int? = null,
) : BaseProduct()


data class AnimalListUi(
    val id: Long = 0,
    val name: String = "",
    val type: String = "",
    val date: String = "",
    val isGroup: Boolean = false,
    val sex: Boolean? = null,
    val count: String? = null,
    val suffix: Suffix = Suffix.PIECES,
    val foodDay: Double = 0.0,
    val foodDaySuffix: Suffix = Suffix.KILOGRAM_DAY,
    val isArchive: Boolean = false,
    val imagePath: String? = null,
    val currentIcon: Int = 0
)


data class ErrorEntryAnimal(
    val isErrorTitle: Boolean = false,
    val isErrorSlash: Boolean = false,
    val isErrorType: Boolean = false,
    val isErrorCount: Boolean = false, override val hasAnyError: Boolean = false,
) : BaseError



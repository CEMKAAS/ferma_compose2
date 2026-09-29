package com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalTable
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalWithCount
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.supportUi.ProductOperation
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainAnimalCount
import com.zaroslikov.domain.repository.AnimalCountRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.viewModel.EntryNewViewModel2
import com.zaroslikov.fermacompose2.supportFun.YandexMetricRepository

import com.zaroslikov.fermacompose2.supportFun.toConvertDbDouble
import com.zaroslikov.fermacompose2.supportFun.toConvertZeroDouble
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import com.zaroslikov.domain.models.enums.TypeEgg
import com.zaroslikov.fermacompose2.supportFun.toAnimalIconRes
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.utils.IncubatorChicksManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@HiltViewModel
class       AnimalListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val animalRepository: AnimalRepository,
    private val animalCountRepository: AnimalCountRepository,
    private val expensesRepository: ExpensesRepository,
    private val resourceProvider: ResourceProvider,
    private val projectRepository: ProjectRepository,
    private val yandexMetricRepository: YandexMetricRepository,
    private val settingsRepository: SettingsRepository,
    private val incubatorChicksManager: IncubatorChicksManager,
) : EntryNewViewModel2<AnimalListState, AnimalListIntent, AnimalListReduce>(
    AnimalListState(),
    AnimalListReduce(resourceProvider)
) {
    private val itemIdPT: Long = checkNotNull(savedStateHandle[AnimalDestination.itemIdArg])

    init {
        loadDate()
        openIncubatorChicks()
    }

    /**
     * Птенцы из «Инкубатора»: открывает форму новой группы, уже заполненную, — сохраняет
     * её человек, как любую другую. Забираются из менеджера один раз: форма, закрытая
     * без сохранения, второй раз сама не откроется. В архивную ферму не добавляем —
     * выбор фермы архивных не предлагает, это на случай, если её убрали в архив по пути.
     */
    private fun openIncubatorChicks() {
        viewModelScope.launch {
            val chicks = incubatorChicksManager.consume() ?: return@launch
            if (projectRepository.getIsArchiveProject(itemIdPT).first()) return@launch
            val typeList = animalRepository.getTypeAnimal(itemIdPT).first()
            val typeEgg = TypeEgg.entries.firstOrNull {
                resourceProvider.getString(it.toResId()).equals(chicks.type, ignoreCase = true)
            }
            val state = AnimalEntryState2(
                itemIdPT = itemIdPT,
                typeList = typeList,
                title = chicks.name,
                type = typeEgg?.let { resourceProvider.getString(it.toResId()) } ?: chicks.type,
                isAnimalGroup = true,
                count = chicks.count.toString(),
                countSuffix = Suffix.PIECES,
                isDateFactory = true,
                dateBorn = chicks.date,
                dateFactory = chicks.date,
                note = if (chicks.breed.isBlank()) ""
                else resourceProvider.getString(R.string.incubator_chicks_breed_note).format(chicks.breed),
                fromIncubator = chicks.name,
                currentIcon = typeEgg?.toAnimalIconRes(),
            )
            onIntent(AnimalListIntent.RefreshEntryBottomSheetState(true, state))
        }
    }

    override fun onIntent(intent: AnimalListIntent) {
        sendIntent(intent)
        return when (intent) {
            is AnimalListIntent.OpenBottomSheetEntry ->
                loadDataForEntryOrEdit(intent.value, intent.isSaveStateForBottomSheet)

            AnimalListIntent.Insert -> insert()
            is AnimalListIntent.Archive -> archive(intent.id, intent.isArchive)
            is AnimalListIntent.Delete -> delete(0)

            else -> Unit
        }
    }

    private fun archive(id: Long, isArchive: Boolean) {
        viewModelScope.launch {
            animalRepository.updateArchiveAnimalTableById(isArchive, id)
            showSnackbar(if (isArchive) ProductOperation.ARCHIVE else ProductOperation.UNARCHIVE)
        }
    }

    private fun loadDate() {
        viewModelScope.launch {
            val isArchiveProject = projectRepository.getIsArchiveProject(itemIdPT).first()
            combine(
                animalRepository.getAllAnimal(itemIdPT),
                settingsRepository.getSettings(itemIdPT)
            ) { animalList, settings ->
                animalList to settings
            }.collectLatest { (list, settings) ->
                val baseList = list.map { animal -> animal.toUi() }
                val animalList = baseList.filter { !it.isArchive }
                val archiveAnimalList = baseList.filter { it.isArchive }
                updateState {
                    it.copy(
                        idPT = itemIdPT,
                        list = animalList,
                        searchList = animalList,
                        archiveList = archiveAnimalList,
                        searchArchiveList = archiveAnimalList,
                        isLoading = false,
                        isArchiveProject = isArchiveProject,
                        settings = settings
                    )
                }
            }
        }
    }

    private fun loadDataForEntryOrEdit(
        isOpen: Boolean,
        isSaveStateForBottomSheet: Boolean = false
    ) {
        viewModelScope.launch {
            if (!isOpen) {
                val state =
                    if (isSaveStateForBottomSheet) getState().currentProduct
                    else AnimalEntryState2()
                onIntent(
                    AnimalListIntent.RefreshEntryBottomSheetState(
                        false, state, isSaveStateForBottomSheet
                    )
                )
                return@launch
            }
            val newState = if (!getState().isSaveStateForEntry) {
                val typeList = animalRepository.getTypeAnimal(itemIdPT).first()
                AnimalEntryState2(
                    itemIdPT = itemIdPT,
                    typeList = typeList
                )
            } else getState().currentProduct
            onIntent(
                AnimalListIntent.RefreshEntryBottomSheetState(true, newState)
            )
        }
    }


    override fun insert() {
        viewModelScope.launch {
            val idAnimal =
                animalRepository.insertAnimalTable(
                    getState().currentProduct.saveAnimal()
                )

            val pair = getState().currentProduct.updateForSave(idAnimal, itemIdPT)

            val id = animalCountRepository.insertAnimalCountTable(pair.first)

            pair.second?.let {
                expensesRepository.insertExpenses(it.copy(animalCountId = id))
            }
            yandexMetricRepository.metricalAnimal(getState().currentProduct)
            showSnackbar(ProductOperation.ADD)
            loadDataForEntryOrEdit(false)
        }
    }

    override fun delete(id: Long) {
        viewModelScope.launch {
            getState().currentAnimal.let { product ->
                animalRepository.deleteAnimalTable(product.id)
                showSnackbar(ProductOperation.DELETE)
                sendIntent(AnimalListIntent.OpenBottomSheetDelete(null))
            }
        }
    }

    private fun showSnackbar(productOperation: ProductOperation) {
        val (title, isGroup) = if (productOperation == ProductOperation.DELETE) getState().currentAnimal.name to getState().currentAnimal.isGroup
        else getState().currentProduct.title to getState().currentProduct.isAnimalGroup

        val (addTextRes, deleteTextRes) = if (isGroup) R.string.snackbar_animal_add_multiple to R.string.snackbar_animal_delete_multiple
        else R.string.snackbar_animal_add_single to R.string.snackbar_animal_delete_single

        val (archiveTextRes, unarchiveTextRes) = if (isGroup) R.string.snackbar_animal_archive_multiple to R.string.snackbar_animal_unarchive_multiple
        else R.string.snackbar_animal_archive_single to R.string.snackbar_animal_unarchive_single

        showMessage(
            when (productOperation) {
                ProductOperation.ADD -> resourceProvider.getString(addTextRes).format(title)
                ProductOperation.ARCHIVE -> resourceProvider.getString(archiveTextRes)
                ProductOperation.UNARCHIVE -> resourceProvider.getString(unarchiveTextRes)
                else -> resourceProvider.getString(deleteTextRes).format(title)
            }
        )
    }

    private fun AnimalEntryState2.saveAnimal(): DomainAnimalTable {
        return DomainAnimalTable(
            id = itemId,
            name = title.trim(),
            type = type.trim(),
            date = dateBorn,
            dateFactory = if (isDateFactory) null else dateFactory,
            group = isAnimalGroup,
            sex = sex,
            note = note.trim(),
            archive = archive,
            foodDay = if (foodDay.isBlank()) 0.0 else foodDay.toConvertDbDouble(),
            foodDaySuffix = foodDaySuffix,
            currentIcon = currentIcon,
            idPT = itemIdPT
        )
    }

    private fun AnimalEntryState2.updateForSave(
        idAnimal: Long,
        itemIdPT: Long
    ): Pair<DomainAnimalCount, DomainExpensesTable?> {
        val dateFactory2 = if (isDateFactory) dateBorn else dateFactory
        val dateList = dateFactory2.split(".")
        val countAnimal = count.ifBlank { "1" }

        return DomainAnimalCount(
            count = countAnimal,
            suffix = countSuffix,
            date = if (!isDateFactory) dateFactory else dateBorn,
            idAnimal = idAnimal,
            // Птенцы из «Инкубатора» записываются так же, как с закладки своего
            // инкубатора: версия INCUBATOR и то же примечание.
            note = fromIncubator?.let {
                resourceProvider.getString(R.string.bookmark_screen_expenses_animal_note).format(it)
            } ?: "",
            version = when {
                fromIncubator != null -> AnimalCountVersion.INCUBATOR
                price.isNotBlank() -> AnimalCountVersion.EXPENSES
                else -> AnimalCountVersion.ADD
            }
        ) to
                if (price.isNotBlank())
                    DomainExpensesTable(
                        title = title.trim(),
                        count = countAnimal.toConvertZeroDouble(),
                        day = dateList[0].toInt(),
                        month = dateList[1].toInt(),
                        year = dateList[2].toInt(),
                        price = price.toConvertDbDouble(),
                        priceAll = if (isAutoPrice && isAnimalGroup) priceAll.toConvertDbDouble() else null,
                        priceSuffix = getState().settings.currencySuffix,
                        countSuffix = countSuffix,
                        category = resourceProvider.getString(R.string.animal_card_screen_add_category_expenses),
                        note = "",
                        isShowFood = false,
                        idPT = itemIdPT,
                        animalId = idAnimal,
                        animalVaccinationId = null,
                        animalCountId = null,
                        isFood = false,
                    ) else null
    }

    private suspend fun DomainAnimalWithCount.toUi(): AnimalListUi {
        val animalCount = animalCountRepository.getCountAnimalLimit(id).first()
        return AnimalListUi(
            id = id,
            name = name,
            type = type,
            date = getAgeFromDate(dateFactory ?: date),
            isGroup = group,
            sex = if (group) null else sex,
            count = animalCount?.count?.let { if (it.toInt() > 0) it else null },
            suffix = animalCount?.suffix ?: Suffix.KILOGRAM_DAY,
            foodDay = foodDay,
            foodDaySuffix = foodDaySuffix,
            isArchive = isArchive,
            imagePath = imagePath,
            currentIcon = currentIcon ?: R.drawable.baseline_pets_24
        )
    }

    fun getAgeFromDate(dateString: String): String {
        val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val birthDate = LocalDate.parse(dateString, formatter)
        val currentDate = LocalDate.now()

        if (birthDate.isAfter(currentDate)) {
            return "Дата в будущем"
        }

        val period = Period.between(birthDate, currentDate)
        val years = period.years
        val months = period.months

        val yeatsString = resourceProvider.getString(R.string.date_years)
        val monthsString = resourceProvider.getString(R.string.date_months)

        return when {
            years >= 1 -> "$years $yeatsString $months $monthsString"
            else -> {
                val totalMonths = ChronoUnit.MONTHS.between(birthDate, currentDate)
                "$totalMonths $monthsString"
            }
        }
    }

    override fun update() {}
}
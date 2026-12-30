package com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count

import androidx.room.withTransaction
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.domain.repository.FeedSourceLocked
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.DomainAddTable
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.DomainSaleTable
import com.zaroslikov.domain.models.dto.animal.DomainAnimalCountPrice
import com.zaroslikov.domain.models.dto.shared.DomainCountSuffix
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainAnimalCount
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.repository.AnimalCountRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.AnimalWeightRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SaleRepository
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.domain.repository.WarehouseRepository
import com.zaroslikov.domain.repository.WriteOffRepository
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.viewModel.EntryNewViewModel2
import com.zaroslikov.fermacompose2.supportFun.YandexMetricRepository
import com.zaroslikov.fermacompose2.supportFun.toConvertDbDouble
import com.zaroslikov.fermacompose2.supportFun.toConvertZeroDouble
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class AnimalCountViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val database: AppDatabase,
    private val addRepository: AddRepository,
    private val saleRepository: SaleRepository,
    private val expensesRepository: ExpensesRepository,
    private val writeOffRepository: WriteOffRepository,
    private val animalCountRepository: AnimalCountRepository,
    private val animalWeightRepository: AnimalWeightRepository,
    private val animalRepository: AnimalRepository,
    private val resourceProvider: ResourceProvider,
    private val warehouseRepository: WarehouseRepository,
    private val projectRepository: ProjectRepository,
    private val yandexMetricRepository: YandexMetricRepository,
    private val settingRepository: SettingsRepository
) : EntryNewViewModel2<AnimalCountState, AnimalCountIntent, AnimalCountReduce>(
    AnimalCountState(),
    AnimalCountReduce()
) {
    private val itemId: Long = checkNotNull(savedStateHandle[AnimalCountDestination.itemId])
    private val itemIdPT: Long = checkNotNull(savedStateHandle[AnimalCountDestination.itemIdPT])
    private var confirmDelete = CompletableDeferred<Boolean?>()

    init {
        loadData()
    }

    override fun onIntent(intent: AnimalCountIntent) {
        sendIntent(intent)
        return when (intent) {
            // Animal Card
            AnimalCountIntent.SaveGroupPressed -> saveSoloAnimal()

            // Open Bottom Sheet Animal
            is AnimalCountIntent.DialogClicked -> loadDataForEntryOrEdit(
                isOpen = intent.isOpen,
                domain = intent.item,
                version = intent.version,
                isSaveStateForBottomSheet = intent.isSaveStateForBottomSheet
            )

            // Warning Alert Dialog
            is AnimalCountIntent.WarningEndDialogClicked ->
                updateOpenWarningDialog(
                    isOpenWarningsDialog = false, wait = intent.wait,
                    statusWarning = WarningAnimalCount.UPDATE_KILL,
                )

            // Update Count Animal
            is AnimalCountIntent.DeleteCountPressed -> deleteAnimal(intent.value)

            // Add Count Animal
            AnimalCountIntent.InsertAddPressed -> insertAddAnimal()
            AnimalCountIntent.UpdateAddPressed -> updateAddAnimal()

            // Sale Count Animal
            AnimalCountIntent.InsertSalePressed -> insertSaleAnimal()
            AnimalCountIntent.UpdateSalePressed -> editSaleAnimal()

            // WriteOff Count Animal
            AnimalCountIntent.InsertWriteOffPressed -> insertWriteOffAnimal()
            AnimalCountIntent.UpdateWriteOffPressed -> updateWriteOffAnimal()

            // ExpensesCount Animal
            AnimalCountIntent.InsertExpensesPressed -> insertExpensesAnimal()
            AnimalCountIntent.UpdateExpensesPressed -> editExpensesAnimal()

            // Incubator Animal
            AnimalCountIntent.UpdateIncubatorPressed -> editIncubatorAnimal()

            // Kill Count Animal
            AnimalCountIntent.InsertKillChanged -> insertKillAnimal()
            AnimalCountIntent.EditKillChanged -> editKillAnimal()
            else -> Unit
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            val weight = animalWeightRepository.getWeightAnimalLimit(itemId).first()
            val isArchiveProject = projectRepository.getIsArchiveProject(itemIdPT).first()
            val isArchiveAnimal = animalRepository.getAnimal(itemId).first().archive
            combine(
                animalRepository.getAnimal(itemId),
                animalCountRepository.getCountAnimalLimit(itemId),
                animalCountRepository.getCountAnimal(itemId),
                settingRepository.getSettings(itemIdPT)
            ) { animal, count, countList, settings ->
                val uiCountList = countList.map { item ->
                    val kills = updateOpenKillDialog(item.id)
                    item.toUi(productKill = kills)
                }
                LoadDataAnimalCount(animal, count, uiCountList, settings)
            }.collectLatest { data ->
                updateState {
                    it.copy(
                        idPT = itemIdPT,
                        animal = data.animal,
                        countAnimal = data.count?.count,
                        countAnimalSuffix = data.count?.suffix ?: Suffix.PIECES,
                        countList = data.uiCountList,
                        weight = weight,
                        settings = data.settings,
                        isLoading = false,
                        isArchive = isArchiveProject || isArchiveAnimal
                    )
                }
            }
        }
    }

    private fun loadDataForEntryOrEdit(
        isOpen: Boolean,
        domain: DomainAnimalCountPriceUi?,
        version: AnimalCountVersion = AnimalCountVersion.ADD,
        isSaveStateForBottomSheet: Boolean = false
    ) {
        viewModelScope.launch {
            if (!isOpen) {
                val state =
                    if (isSaveStateForBottomSheet) getState().currentProduct
                    else CountItem()
                onIntent(
                    AnimalCountIntent.RefreshEntryBottomSheetState(
                        false, state, isSaveStateForBottomSheet, version
                    )
                )
                return@launch
            }
            Log.i(
                "count_animal",
                " !getState().isSaveStateForEntry = ${!getState().isSaveStateForEntry}"
            )
            Log.i("count_animal", " domain != null = ${domain != null}")
            Log.i(
                "count_animal",
                " version != getState().saveAnimalCountVersion = ${version != getState().saveAnimalCountVersion}"
            )
            Log.i(
                "count_animal",
                " total = ${!getState().isSaveStateForEntry || domain != null || version != getState().saveAnimalCountVersion}"
            )

            val newState =
                if (!getState().isSaveStateForEntry || domain != null || version != getState().saveAnimalCountVersion) {
                    val titleDeferred =
                        async { addRepository.getItemsTitleAddList(itemIdPT, false).first() }
                    val buyerDeferred =
                        async { saleRepository.getItemsBuyerSaleList(itemIdPT).first() }

                    val baseState = CountItem(
                        version = version,
                        suffix = getState().countAnimalSuffix,
                        itemIdPT = itemIdPT,
                        buyerList = buyerDeferred.await(),
                        titleList = titleDeferred.await(),
                    )
                    domain?.let { baseState.toUiMap22(it) } ?: baseState
                } else getState().currentProduct
            onIntent(
                AnimalCountIntent.RefreshEntryBottomSheetState(
                    true, newState
                )
            )
        }
    }

    private suspend fun updateOpenKillDialog(idCount: Long): List<ProductKill> {
        val productList = addRepository.getProductKillList(idCount).first()
        val mappedProducts = productList.map { add ->
            ProductKill(
                idProduct = add.id,
                title = add.title,
                isEntry = false,
                countProduct = add.count.toString(), // Double -> String
                suffixProduct = add.countSuffix
            )
        }
        return mappedProducts.ifEmpty { emptyList() }
    }

    // Action Animal
    private fun validation(
        transaction: Transaction,
        mainAction: suspend () -> Unit
    ) {
        viewModelScope.launch {
            val isError = validationCalculate(transaction)
            val confirmed = awaitConfirmationIfNeeded(isError)
            if (confirmed) {
                try {
                    mainAction()
                } catch (_: FeedSourceLocked) {
                    showMessage(resourceProvider.getString(R.string.feed_source_locked))
                    return@launch
                }
                showSnackbar(transaction)
                loadDataForEntryOrEdit(false, null)
                transferToIndividual()
            }
        }
    }

    private fun deleteAnimal(id: Long) {
        if (getState().countList.find { it.id == id }?.version?.isTransfer == true) return
        viewModelScope.launch {
            val isError = validationCalculate(Transaction.DELETE, true, id)
            val confirmed = awaitConfirmationIfNeeded(isError)
            if (confirmed) {
                try {
                    animalCountRepository.deleteAnimalCountTable(id)
                } catch (_: FeedSourceLocked) {
                    showMessage(resourceProvider.getString(R.string.feed_source_locked))
                    return@launch
                }
                transferToIndividual()
                showSnackbar(Transaction.DELETE)
            }
        }
    }

    // Add Count Animal
    fun insertAddAnimal() {
        viewModelScope.launch {
            animalCountRepository.insertAnimalCountTable(domainAnimalCount())
            animalRepository.updateAnimalTable(getState().animal.asGroup())
            yandexMetricRepository.metricalAnimalCount(domainAnimalCount())
            showSnackbar(Transaction.INSERT)
            loadDataForEntryOrEdit(false, null)
            transferToIndividual()
        }
    }

    private fun updateAddAnimal() {
        validation(
            transaction = Transaction.UPDATE,
            mainAction = {
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
            }
        )
    }

    // Sale Count Animal
    private fun insertSaleAnimal() {
        validation(
            transaction = Transaction.INSERT,
            mainAction = {
                val countId =
                    animalCountRepository.insertAnimalCountTable(domainAnimalCount())
                yandexMetricRepository.metricalAnimalCount(domainAnimalCount())
                saleRepository.insertSale(domainSale(countId))
            }
        )
    }

    private fun editSaleAnimal() {
        validation(
            transaction = Transaction.UPDATE,
            mainAction = {
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
                saleRepository.updateSale(domainSale())
            }
        )
    }

    // Write Off
    private fun insertWriteOffAnimal() {
        validation(
            transaction = Transaction.INSERT,
            mainAction = {
                val countId = animalCountRepository.insertAnimalCountTable(domainAnimalCount())
                yandexMetricRepository.metricalAnimalCount(domainAnimalCount())
                writeOffRepository.insertWriteOff(domainWriteOff(countId))
            }
        )
    }

    private fun updateWriteOffAnimal() {
        validation(
            transaction = Transaction.UPDATE,
            mainAction = {
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
                writeOffRepository.updateWriteOff(domainWriteOff())
            }
        )
    }

    //Expenses Animal
    private fun insertExpensesAnimal() {
        validation(
            transaction = Transaction.INSERT,
            mainAction = {
                val countId = animalCountRepository.insertAnimalCountTable(domainAnimalCount())
                expensesRepository.insertExpenses(domainExpenses(countId))
                yandexMetricRepository.metricalAnimalCount(domainAnimalCount())
                animalRepository.updateAnimalTable(getState().animal.asGroup())
            }
        )
    }

    private fun editExpensesAnimal() {
        validation(
            transaction = Transaction.UPDATE,
            mainAction = {
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
                expensesRepository.updateExpenses(domainExpenses())
            }
        )
    }

    private fun editIncubatorAnimal() {
        validation(
            transaction = Transaction.UPDATE,
            mainAction = {
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
                val expensesId = getState().currentProduct.tableId
                val hasPrice = getState().currentProduct.price.isNotBlank()

                when {
                    expensesId == null && hasPrice ->
                        expensesRepository.insertExpenses(domainExpenses())

                    expensesId != null && hasPrice ->
                        expensesRepository.updateExpenses(domainExpenses())

                    expensesId != null && !hasPrice ->
                        expensesRepository.deleteExpensesById(expensesId)
                }
            }
        )
    }

    // Kill Animal
    private fun insertKillAnimal() {
        validation(
            transaction = Transaction.INSERT,
            mainAction = {
                val productList = getState().currentProduct.productKillList
                val countId =
                    animalCountRepository.insertAnimalCountTable(domainAnimalCount())
                writeOffRepository.insertWriteOff(
                    domainWriteOff(
                        countId,
                        reasonNote(productList)
                    )
                )
                yandexMetricRepository.metricalAnimalCount(domainAnimalCount())
                productList.forEach { product ->
                    addRepository.insertAdd(domainAdd(product, countId))
                }
            }
        )
    }

    private fun editKillAnimal() {
        validation(
            transaction = Transaction.UPDATE,
        ) {
            database.withTransaction {
                val productList = getState().currentProduct.productKillList
                animalCountRepository.updateAnimalCountTable(domainAnimalCount())
                writeOffRepository.updateWriteOff(domainWriteOff(note = reasonNote(productList)))
                productList.forEach { product ->
                    when {
                        product.idProduct == 0L && product.isVisibility ->
                            addRepository.insertAdd(domainAdd(product))

                        product.idProduct != 0L && !product.isVisibility ->
                            addRepository.deleteAddById(product.idProduct)

                        product.idProduct != 0L && product.isVisibility ->
                            addRepository.updateAdd(domainAdd(product))

                        else -> {}
                    }
                }
            }
        }
    }

    private fun reasonNote(productList: List<ProductKill>): String {
        return resourceProvider.getString(R.string.animal_card_screen_kill_add_product) + productList.mapIndexed { index, it ->
            "${index + 1}. ${it.title} - ${it.countProduct} ${resourceProvider.getString(it.suffixProduct.toResId())}"
        }.joinToString("\n")
    }

    // Kill Animal Count
    private suspend fun updateWarehouseUiStateSync(name: String): List<DomainCountSuffix> {
        return warehouseRepository
            .getCurrentBalanceProductList(name, itemIdPT)
            .firstOrNull() ?: emptyList()
    }

    // Animal Card
    private suspend fun awaitConfirmationIfNeeded(isError: Boolean): Boolean {
        return if (isError)
            suspendCancellableCoroutine { continuation ->
                confirmDelete = CompletableDeferred()
                viewModelScope.launch {
                    val confirmed = confirmDelete.await()
                    continuation.resume(confirmed == true) { cause, _, _ -> }
                }
            } else true
    }

    private fun validationCalculate(
        transaction: Transaction,
        isDelete: Boolean = false,
        id: Long? = null
    ): Boolean {
        val currentProduct = getState().currentProduct
        val choiceAnimal = id?.let { getState().countList.find { it.id == id } }

        val countAll = getState().countAnimal?.toDoubleOrNull()?.roundToInt() ?: 0
        val count = (choiceAnimal?.count ?: currentProduct.count).toConvertZeroDouble().roundToInt()
        val countOld = currentProduct.oldCount.toConvertZeroDouble().roundToInt()
        val version = choiceAnimal?.version ?: currentProduct.version

        val isErrorMinus = if (countAll >= 0) when (transaction) {
            Transaction.INSERT -> insert2(countAll, count, version)
            Transaction.UPDATE -> edit2(countAll, countOld, count, version)
            Transaction.DELETE -> delete2(countAll, count, version)
        } else false

        val statusWarning = when {
            isErrorMinus && isDelete && AnimalCountVersion.KILL == version -> WarningAnimalCount.DELETE_MINUS_KILL
            !isErrorMinus && isDelete && AnimalCountVersion.KILL == version -> WarningAnimalCount.DELETE_KILL

            isErrorMinus && isDelete && AnimalCountVersion.KILL != version -> WarningAnimalCount.DELETE_MINUS
            !isErrorMinus && isDelete && AnimalCountVersion.KILL != version -> WarningAnimalCount.DELETE

            isErrorMinus && !isDelete && AnimalCountVersion.KILL == version -> WarningAnimalCount.UPDATE_MINUS_KILL
            !isErrorMinus && !isDelete && AnimalCountVersion.KILL == version -> WarningAnimalCount.UPDATE_KILL

            isErrorMinus && !isDelete && AnimalCountVersion.KILL != version -> WarningAnimalCount.UPDATE_MINUS
            else -> null
        }

        return if (statusWarning != null) {
            updateOpenWarningDialog(
                isOpenWarningsDialog = true,
                wait = true,
                statusWarning = statusWarning
            )
            true
        } else false
    }

    private fun updateOpenWarningDialog(
        isOpenWarningsDialog: Boolean,
        wait: Boolean,
        statusWarning: WarningAnimalCount
    ) {
        if (!isOpenWarningsDialog) {
            updateState {
                it.copy(
                    openWarningDialog = isOpenWarningsDialog
                )
            }
            confirmDelete.complete(wait)
            return
        }

        val textWarning =
            when (statusWarning) {
                WarningAnimalCount.DELETE_KILL -> R.string.animal_count_screen_warning_product_delete_all_text
                WarningAnimalCount.DELETE_MINUS_KILL -> R.string.animal_count_screen_warning_minus_and_delete_text

                WarningAnimalCount.DELETE -> R.string.animal_count_screen_warning_delete
                WarningAnimalCount.DELETE_MINUS -> R.string.animal_count_screen_warning_delete_minus

                WarningAnimalCount.UPDATE_KILL -> R.string.animal_count_screen_warning_product_update_kill
                WarningAnimalCount.UPDATE_MINUS_KILL -> R.string.animal_count_screen_warning_product_update_minus_kill

                WarningAnimalCount.UPDATE_MINUS -> R.string.animal_count_screen_warning_text
            }
        updateState {
            it.copy(
                openWarningDialog = isOpenWarningsDialog,
                statusWarningDialog = statusWarning,
                textWarning = textWarning
            )
        }
        confirmDelete.complete(wait)
    }

    private fun insert2(countAll: Int, count: Int, version: AnimalCountVersion): Boolean {
        return when (version) {
            AnimalCountVersion.ADD, AnimalCountVersion.EXPENSES, AnimalCountVersion.INCUBATOR, AnimalCountVersion.TRANSFER_IN ->
                false

            // Вход в группу и выход из неё поголовье животного не меняют
            AnimalCountVersion.HERD_JOIN, AnimalCountVersion.HERD_LEAVE -> false

            AnimalCountVersion.SALE, AnimalCountVersion.WRITE_OFF, AnimalCountVersion.KILL, AnimalCountVersion.TRANSFER_OUT ->
                0 > countAll - count
        }
    }

    private fun edit2(
        countAll: Int,
        countOld: Int,
        count: Int,
        version: AnimalCountVersion
    ): Boolean {
        return when (version) {
            AnimalCountVersion.ADD, AnimalCountVersion.EXPENSES, AnimalCountVersion.INCUBATOR, AnimalCountVersion.TRANSFER_IN ->
                0 > (countAll - (countOld - count))

            // Вход в группу и выход из неё поголовье животного не меняют
            AnimalCountVersion.HERD_JOIN, AnimalCountVersion.HERD_LEAVE -> false

            AnimalCountVersion.SALE, AnimalCountVersion.WRITE_OFF, AnimalCountVersion.KILL, AnimalCountVersion.TRANSFER_OUT ->
                0 > (countAll + (countOld - count))
        }
    }

    private fun delete2(countAll: Int, count: Int, version: AnimalCountVersion): Boolean {
        return when (version) {
            AnimalCountVersion.ADD, AnimalCountVersion.EXPENSES, AnimalCountVersion.INCUBATOR, AnimalCountVersion.TRANSFER_IN ->
                0 > countAll - count

            // Вход в группу и выход из неё поголовье животного не меняют
            AnimalCountVersion.HERD_JOIN, AnimalCountVersion.HERD_LEAVE -> false

            AnimalCountVersion.SALE, AnimalCountVersion.WRITE_OFF, AnimalCountVersion.KILL, AnimalCountVersion.TRANSFER_OUT ->
                0 > countAll + count
        }
    }

    private suspend fun transferToIndividual() {
        val animal = getState().animal
        val countAnimalAll = animalCountRepository
            .getCountAnimalLimit(itemId)
            .first()?.count?.toDoubleOrNull()?.roundToInt() ?: 0

        when {
            countAnimalAll == 1 && animal.group ->
                sendIntent(AnimalCountIntent.OpenSoloDialogClicked(true))

            countAnimalAll > 1 && !animal.group ->
                animalRepository.updateAnimalTable(animal.asGroup())

            else -> Unit
        }
    }

    private fun saveSoloAnimal() {
        viewModelScope.launch {
            val animal = getState().animal
            animalRepository.updateAnimalTable(
                animal.copy(
                    group = false,
                    type = AnimalSpecies.adaptType(animal.type, isGroup = false, sex = animal.sex)
                )
            )
            showMessage(resourceProvider.getString(R.string.snackbar_animal_sex))
        }
    }

    /** Особь стала группой: «Корова»/«Бык» → «Коровы»; свой тип не меняется. */
    private fun DomainAnimalTable.asGroup(): DomainAnimalTable =
        copy(group = true, type = AnimalSpecies.adaptType(type, isGroup = true, sex = sex))

    override fun insert() {}
    override fun update() {}
    override fun delete(id: Long) {}

    private fun showSnackbar(transaction: Transaction) {
        val (count, suffix) = getState().currentProduct.count to
                resourceProvider.getString(getState().currentProduct.suffix.toResId())
        showMessage(
            when (transaction) {
                Transaction.INSERT -> resourceProvider.getString(R.string.snackbar_count_add)
                    .format(count, suffix)

                Transaction.UPDATE -> resourceProvider.getString(R.string.snackbar_count_update)
                    .format(count, suffix)

                Transaction.DELETE -> resourceProvider.getString(R.string.snackbar_count_delete)
            }
        )
    }


    private fun CountItem.toUiMap22(
        domain: DomainAnimalCountPriceUi
    ): CountItem {
        return copy(
            id = domain.id,
            count = domain.count,
            suffix = domain.suffix,
            oldCount = domain.count,
            date = domain.date,
            animalId = domain.animalId,
            note = domain.note,
            version = domain.version ?: AnimalCountVersion.ADD,
            price = domain.price?.formatNumber(false) ?: "",
            priceAll = domain.priceAll?.formatNumber() ?: "",
            isAutoCalculate = domain.priceAll != null,
            buyer = domain.buyer ?: "",
            tableId = domain.tableId,
            itemIdPT = domain.idPT ?: 0,
            writeOffStatus = domain.writeOffStatus ?: false,
            isEntry = false,
            productKillList = domain.productKill,
            femalesCount = domain.femalesCount.takeIf { it > 0 }?.toString().orEmpty(),
            malesCount = domain.malesCount.takeIf { it > 0 }?.toString().orEmpty(),
            oldFemalesCount = domain.femalesCount,
            oldMalesCount = domain.malesCount,
            buyerList = buyerList,
            titleList = titleList
        )
    }

    private fun domainAnimalCount(): DomainAnimalCount {
        val state = getState().currentProduct
        return DomainAnimalCount(
            id = state.id,
            count = state.count.trim(),
            suffix = state.suffix,
            date = state.date,
            idAnimal = itemId,
            note = state.note.trim(),
            version = state.version,
            // Член сборной группы: запись попадает и в историю поголовья группы
            herdId = getState().animal.herdId,
            // Обезличенная группа: пол уходящих или пришедших
            femalesCount = state.sexCount { it.femalesCount },
            malesCount = state.sexCount { it.malesCount }
        )
    }

    private fun domainAdd(productKill: ProductKill, countId: Long? = null): DomainAddTable {
        val dateList = getState().currentProduct.date.split(".")

        val domain = DomainAddTable(
            id = productKill.idProduct,
            title = productKill.title.trim(),
            count = productKill.countProduct.toConvertZeroDouble(),
            countSuffix = productKill.suffixProduct,
            priceSuffix = getState().settings.currencySuffix,
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            category = resourceProvider.getString(R.string.animal_card_screen_category_kill),
            note = resourceProvider.getString(R.string.animal_card_screen_note_kill),
            price = 0.0,
            idPT = itemIdPT,
            animalId = itemId,
            animalCountId = countId ?: getState().currentProduct.id
        )
        Log.i("count23", "domainAdd: $domain")
        return domain
    }

    private fun domainWriteOff(
        countId: Long? = null,
        note: String? = null
    ): DomainWriteOffTable {
        val state = getState().currentProduct
        val dateList = state.date.split(".")
        return DomainWriteOffTable(
            id = state.tableId ?: 0,
            title = getState().animal.name.trim(),
            count = state.count.toConvertDbDouble(),
            countSuffix = state.suffix,
            price = if (state.price.isBlank()) null else state.price.toConvertDbDouble(),
            priceAll = if (state.price.isBlank()) null else if (state.isAutoCalculate) state.priceAll.toConvertDbDouble() else null,
            priceSuffix = if (state.price.isBlank()) null else getState().settings.currencySuffix,
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            status = state.writeOffStatus,
            note = note?.trim()
                ?: resourceProvider.getString(R.string.animal_card_screen_note_write_off),
            idPT = itemIdPT,
            animalCountId = countId ?: state.id,
            productOrigin = null
        )
    }

    private fun domainExpenses(animalCountId: Long? = null): DomainExpensesTable {
        val state = getState().currentProduct
        val dateList = state.date.split(".")
        return DomainExpensesTable(
            id = state.tableId ?: 0,
            title = getState().animal.name.trim(),
            count = state.count.toConvertDbDouble(),
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            price = state.price.toConvertZeroDouble(),
            priceAll = if (state.isAutoCalculate && state.price.isNotBlank()) state.priceAll.toConvertDbDouble() else null,
            priceSuffix = getState().settings.currencySuffix,
            countSuffix = state.suffix,
            category = resourceProvider.getString(R.string.animal_card_screen_add_category_expenses),
            note = resourceProvider.getString(R.string.animal_card_screen_note_expenses),
            isShowFood = false,
            idPT = itemIdPT,
            animalId = itemId,
            animalCountId = animalCountId ?: state.id,
            isFood = false
        )
    }

    private fun domainSale(countId: Long? = null): DomainSaleTable {
        val state = getState().currentProduct
        val dateList = state.date.split(".")
        return DomainSaleTable(
            id = state.tableId ?: 0,
            title = getState().animal.name.trim(),
            count = state.count.toConvertDbDouble(),
            countSuffix = state.suffix,
            price = state.price.toConvertZeroDouble(),
            priceAll = if (state.isAutoCalculate) state.priceAll.toConvertDbDouble() else null,
            priceSuffix = getState().settings.currencySuffix,
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            category = resourceProvider.getString(R.string.animal_card_screen_category_sale),
            buyer = state.buyer.trim(),
            note = resourceProvider.getString(R.string.animal_card_screen_note_sale),
            idPT = itemIdPT,
            animalId = itemId,
            animalCountId = countId ?: state.id,
            productOrigin = null
        )
    }

    private fun DomainAnimalCountPrice.toUi(productKill: List<ProductKill>): DomainAnimalCountPriceUi {
        return DomainAnimalCountPriceUi(
            id = id,
            count = count,
            suffix = suffix,
            date = date,
            animalId = animalId,
            note = note,
            version = version,
            price = price,
            priceAll = priceAll,
            buyer = buyer,
            writeOffStatus = writeOffStatus,
            tableId = tableId,
            idPT = idPT,
            productKill = productKill,
            femalesCount = femalesCount,
            malesCount = malesCount
        )
    }
}
/** Пол в записи: поля есть только у обезличенной группы, у остальных пусто — 0. */
private fun CountItem.sexCount(value: (CountItem) -> String): Int =
    if (version.sign != 0) value(this).toIntOrNull() ?: 0 else 0

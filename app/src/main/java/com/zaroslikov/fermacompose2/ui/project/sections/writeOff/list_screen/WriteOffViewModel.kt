package com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen

import com.zaroslikov.domain.repository.FeedSourceLocked
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto
import com.zaroslikov.domain.models.dto.template.DomainWriteOffTemplateDto
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.TemplateType
import com.zaroslikov.domain.models.enums.supportUi.ProductOperation
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.models.table.template.DomainTemplateTable
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.repository.AppSettingsRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.domain.repository.WarehouseRepository
import com.zaroslikov.domain.repository.WriteOffRepository
import com.zaroslikov.domain.repository.RecyclingRepository
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.readyDateTime
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toCountText
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toIngredientCountText
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toRecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.readyDateTime
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.start
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.findRecycling
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.RecyclingForm
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.RecyclingIngredientForm
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.RecyclingProductForm
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.RecyclingReadyMode
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.recyclingStart
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.recycling.toFormString
import com.zaroslikov.fermacompose2.supportFun.formatterTime
import java.time.LocalTime
import com.zaroslikov.fermacompose2.supportFun.nowIso
import com.zaroslikov.fermacompose2.supportFun.toIso
import java.time.LocalDateTime
import com.zaroslikov.domain.repository.template.TemplateRepository
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.intent.QrCodeIntent
import com.zaroslikov.fermacompose2.base.intent.TemplateIntent
import com.zaroslikov.fermacompose2.base.viewModel.EntryNewViewModel3
import com.zaroslikov.fermacompose2.supportFun.YandexMetricRepository
import com.zaroslikov.fermacompose2.supportFun.build
import com.zaroslikov.fermacompose2.supportFun.formatDateToString
import com.zaroslikov.fermacompose2.supportFun.toConvertDbDouble
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.toConvertZeroDouble
import com.zaroslikov.fermacompose2.supportFun.toSuffixList
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.QrCodeWarningType
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.QrPayload
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateFieldsState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateItem
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.mapperToBrieflyItem
import com.zaroslikov.fermacompose2.utils.QrGenerator
import com.zaroslikov.fermacompose2.utils.QrNavigationManager
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.isNotEmpty
import kotlin.text.contains
import kotlin.text.isNotBlank
import kotlin.text.trim

@HiltViewModel
class WriteOffViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val qrGenerator: QrGenerator,
    private val addRepository: AddRepository,
    private val writeOffRepository: WriteOffRepository,
    private val recyclingRepository: RecyclingRepository,
    private val qrNavigationManager: QrNavigationManager,
    private val warehouseRepository: WarehouseRepository,
    private val settingsRepository: SettingsRepository,
    private val resourceProvider: ResourceProvider,
    private val projectRepository: ProjectRepository,
    private val templateRepository: TemplateRepository,
    private val yandexMetricRepository: YandexMetricRepository,
    private val appSettingsRepository: AppSettingsRepository
) : EntryNewViewModel3<WriteOffListState, WriteOffListIntent, WriteOffListReduce>(
    initialState = WriteOffListState(),
    reducer = WriteOffListReduce(resourceProvider),
    qrGenerator = qrGenerator,
    resourceProvider = resourceProvider,
    projectRepository = projectRepository,
    qrNavigationManager = qrNavigationManager,
    templateRepository = templateRepository,
    appSettingsRepository = appSettingsRepository
) {

    private val _itemIdPT: Long = checkNotNull(savedStateHandle[WriteOffDestination.itemIdArg])
    private val recyclingRefreshes = MutableStateFlow(0)
    internal val recyclingSummary = recyclingRepository.observeSummary(_itemIdPT)

    init {
        loadData()
        loadTemplate(TemplateType.WRITE_OFF)
    }

    override fun onIntent(intent: WriteOffListIntent) {
        sendIntent(intent)
        when (intent) {
            is WriteOffListIntent.LoadDataForDetailNomenclatura ->
                loadDataForDetailNomenclatura(intent.value)

            is WriteOffListIntent.OpenBottomSheetEntry ->
                loadDataForEntryOrEdit(
                    intent.isOpen,
                    intent.id,
                    intent.isSaveStateForBottomSheet,
                    intent.isTemplate
                )

            is WriteOffListIntent.TitleAndSuffix ->
                updateWarehouseUiState(intent.title, intent.writeOffProductOrigin)

            is WriteOffListIntent.RecyclingIngredientChoice ->
                updateIngredientWarehouse(intent.key, intent.title, intent.productOrigin)

            is WriteOffListIntent.OpenRecyclingEdit ->
                viewModelScope.launch { openRecyclingEdit(intent.id) }

            is WriteOffListIntent.CompleteRecyclingProduct -> completeRecyclingProduct(intent.productId)
            WriteOffListIntent.DeleteRecycling -> deleteRecycling()
            WriteOffListIntent.DisposeRecycling -> disposeRecycling()

            WriteOffListIntent.Insert -> insert()
            WriteOffListIntent.Update -> update()
            is WriteOffListIntent.Delete -> delete()

            else -> Unit
        }
    }

    override fun onQrCodeIntent(intent: QrCodeIntent) {
        sendQrCodeIntent(intent)
        when (intent) {
            is QrCodeIntent.CreateQrCodeClick -> generateQrCode(intent.value)
            is QrCodeIntent.RecoverClick -> recover(intent.value)
            is QrCodeIntent.QrDetected -> qrScanner(intent.value, TemplateType.WRITE_OFF, _itemIdPT)
            else -> Unit
        }
    }

    override fun loadData() {
        viewModelScope.launch {
            val isArchive = projectRepository.getIsArchiveProject(_itemIdPT).first()
            // Продукция, чья дата готовности наступила, поступает на склад
            refreshRecycling()
            combine(
                writeOffRepository.getAllWriteOffItems(_itemIdPT),
                addRepository.getItemsTitleAddList(_itemIdPT, false),
                settingsRepository.getSettings(_itemIdPT),
                recyclingRepository.getRecyclingList(_itemIdPT),
                recyclingRefreshes
            ) { addList, titleList, settings, recyclingList, _ ->
                val brieflyList = brieflyList(addList, settings)
                val now = LocalDateTime.now()
                val recyclingItems = recyclingList.map { it.toRecyclingItem(now) }
                LoadDataWriteOffList(addList, brieflyList, titleList, settings) to recyclingItems
            }.collectLatest { (data, recyclingItems) ->
                val (writeOffItems, writeOffBrieflyItems, titleList, setting) = data
                updateState {
                    it.copy(
                        idPT = _itemIdPT,
                        recyclingItems = recyclingItems,
                        mainList = it.mainList.copy(
                            items = writeOffItems,
                            brieflyItems = writeOffBrieflyItems
                        ),
                        searchState = it.searchState.copy(
                            searchResults = writeOffItems,
                            searchBrieflyResults = writeOffBrieflyItems
                        ),
                        isNotProduction = titleList.isNotEmpty(),
                        settings = setting,
                        isLoading = false,
                        isArchive = isArchive
                    )
                }
            }
        }
    }

    internal suspend fun refreshRecycling() {
        try {
            recyclingRepository.completeDueRecycling(nowIso())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("WriteOffViewModel", "Не удалось обновить партии переработки", error)
        }
        // Таймер обновляет прогресс, даже если состав партий не изменился.
        recyclingRefreshes.update { it + 1 }
    }

    private fun brieflyList(
        list: List<DomainWriteOffTable>,
        settings: DomainSettings
    ): List<BrieflyItem> {
        return list
            .groupBy { it.title }
            .map { (title, items) ->
                mapperToBrieflyItem(title, items, settings = settings)
            }
    }


    private suspend fun getDetailsName(name: String): List<DomainWriteOffTable> {
        return writeOffRepository.getBrieflyDetailsItemWriteOff(_itemIdPT, name).first()
    }

    override fun insert() {
        if (getState().currentProduct.product.isRecycling) return insertRecycling()
        viewModelScope.launch {
            val currentProduct = getState().currentProduct
            writeOffRepository.insertWriteOff(currentProduct.product.updateForSave())
            yandexMetricRepository.metricalWriteOff(currentProduct)
            if (currentProduct.template.isTemplateEntry)
                sendIntent(WriteOffListIntent.OpenTemplateBottomSheetClick(false))
            else {
                showSnackbar(ProductOperation.ADD)
                loadDataForEntryOrEdit(false, null)
            }
        }
    }

    override fun update() {
        if (getState().currentProduct.product.isRecycling) return updateRecycling()
        viewModelScope.launch {
            try {
                writeOffRepository.updateWriteOff(getState().currentProduct.product.updateForSave())
                if (getState().productDetail != null)
                    updateState { it.copy(productDetail = getState().currentProduct.product.updateForSave()) }
                showSnackbar(ProductOperation.EDIT)
                loadDataForEntryOrEdit(false, null)
            } catch (_: FeedSourceLocked) {
                loadDataForEntryOrEdit(false, null)
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
        }
    }

    override fun delete() {
        viewModelScope.launch {
            try {
                getState().productDetail?.let { product ->
                    writeOffRepository.deleteWriteOff(product.id)
                    showSnackbar(ProductOperation.DELETE)
                    sendIntent(WriteOffListIntent.OpenBottomSheetDelete(null))
                }
            } catch (_: FeedSourceLocked) {
                sendIntent(WriteOffListIntent.OpenBottomSheetDelete(null))
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
        }
    }

    /** Сырьё списывается сразу; каждая позиция продукции — в учёт сразу или в свою дату готовности. */
    private fun insertRecycling() {
        viewModelScope.launch {
            val product = getState().currentProduct.product
            val form = product.recycling
            // «Через N часов» отсчитываются от даты и времени постановки на переработку
            val (recycling, products, ingredients) = product.toRecyclingDomain(form.start(product.date))
            val now = LocalDateTime.now()
            recyclingRepository.insertRecycling(recycling, products, ingredients, now.toIso())
            val (ready, delayed) = products.partition { item ->
                item.readyDateTime()?.isAfter(now) != true
            }
            showMessage(
                when {
                    delayed.isEmpty() -> resourceProvider.getString(R.string.snackbar_recycling_add_ready)
                        .format(ready.toCountText(resourceProvider))

                    ready.isEmpty() -> resourceProvider.getString(R.string.snackbar_recycling_add)
                        .format(delayed.toCountText(resourceProvider))

                    else -> resourceProvider.getString(R.string.snackbar_recycling_add_mixed).format(
                        ready.toCountText(resourceProvider),
                        delayed.toCountText(resourceProvider)
                    )
                }
            )
            loadDataForEntryOrEdit(false, null)
        }
    }

    /**
     * Правка партии: время начала сохраняется из формы и тогда, когда ни один товар не «зреет»,
     * чтобы правка не сдвигала его на момент сохранения.
     */
    private fun updateRecycling() {
        viewModelScope.launch {
            try {
                val product = getState().currentProduct.product
                val form = product.recycling
                val start = recyclingStart(product.date, LocalTime.parse(form.startTime))
                val (recycling, products, ingredients) = product.toRecyclingDomain(start)
                recyclingRepository.updateRecycling(recycling, products, ingredients, nowIso())
                showMessage(
                    resourceProvider.getString(R.string.snackbar_recycling_update)
                        .format(products.toCountText(resourceProvider))
                )
                loadDataForEntryOrEdit(false, null)
            } catch (_: FeedSourceLocked) {
                loadDataForEntryOrEdit(false, null)
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
        }
    }

    /** Партия, её продукция (id из формы, у новой 0) и сырьё; [WriteOffProduct.itemId] — id партии. */
    private fun WriteOffProduct.toRecyclingDomain(
        start: LocalDateTime
    ): Triple<DomainRecycling, List<DomainRecyclingProduct>, List<DomainWriteOffTable>> {
        val recycling = DomainRecycling(
            id = itemId,
            day = start.dayOfMonth,
            month = start.monthValue,
            year = start.year,
            startHour = start.hour,
            startMinute = start.minute,
            note = note.trim(),
            idPT = _itemIdPT
        )
        val products = this.recycling.products.map { item ->
            val ready = item.readyDateTime(start)
            DomainRecyclingProduct(
                id = item.id ?: 0,
                recyclingId = itemId,
                title = item.title.trim(),
                count = item.count.toConvertDbDouble(),
                countSuffix = item.countSuffix,
                readyDay = ready?.dayOfMonth,
                readyMonth = ready?.monthValue,
                readyYear = ready?.year,
                readyHour = ready?.hour,
                readyMinute = ready?.minute,
                idPT = _itemIdPT
            )
        }
        val ingredients = this.recycling.ingredients.map { ingredient ->
            DomainWriteOffTable(
                title = ingredient.title.trim(),
                count = ingredient.count.toConvertDbDouble(),
                countSuffix = ingredient.countSuffix,
                productOrigin = ingredient.productOrigin,
                day = start.dayOfMonth,
                month = start.monthValue,
                year = start.year,
                status = true,
                note = "",
                idPT = _itemIdPT
            )
        }
        return Triple(recycling, products, ingredients)
    }

    /** Открывает форму ввода в режиме переработки, заполненную партией [recyclingId]. */
    private suspend fun openRecyclingEdit(recyclingId: Long) {
        val item = getState().recyclingItems.findRecycling(recyclingId) ?: return
        val state = loadDataForPickList().toRecyclingUi(item)
        sendIntent(WriteOffListIntent.RefreshEntryBottomSheetState(true, state))
        state.product.recycling.ingredients.forEach { ingredient ->
            ingredient.productOrigin?.let { updateIngredientWarehouse(ingredient.key, ingredient.title, it) }
        }
    }

    /**
     * Форма правки партии: у товара, чей момент готовности позже начала переработки, —
     * «Дата и время» с этим моментом; поступивший сразу (готовность не позже начала) — без срока.
     */
    private fun WriteOffProductState.toRecyclingUi(item: RecyclingItem): WriteOffProductState {
        val recycling = item.recycling
        val start = LocalDateTime.of(
            recycling.year, recycling.month, recycling.day,
            recycling.startHour ?: 0, recycling.startMinute ?: 0
        )
        val ingredients = item.ingredients.mapIndexed { index, ingredient ->
            RecyclingIngredientForm(
                key = index.toLong(),
                title = ingredient.title,
                countSuffix = ingredient.countSuffix,
                productOrigin = ingredient.productOrigin,
                count = ingredient.count.formatNumber(false)
            )
        }
        val products = item.products.mapIndexed { index, productItem ->
            val domain = productItem.product
            val ready = domain.readyDateTime()?.takeIf { it.isAfter(start) }
            val form = RecyclingProductForm(
                key = (ingredients.size + index).toLong(),
                id = domain.id,
                title = domain.title,
                count = domain.count.formatNumber(false),
                countSuffix = domain.countSuffix
            )
            if (ready == null) form
            else form.copy(
                readyMode = RecyclingReadyMode.DATE_TIME,
                readyDate = ready.toLocalDate().toFormString(),
                readyTime = formatterTime(ready.hour, ready.minute)
            )
        }
        return copy(
            product = product.copy(
                itemId = recycling.id,
                date = formatDateToString(recycling.day, recycling.month, recycling.year),
                note = recycling.note,
                isEntry = false,
                isRecycling = true,
                recycling = RecyclingForm(
                    ingredients = ingredients,
                    products = products,
                    nextKey = (ingredients.size + products.size).toLong(),
                    startTime = formatterTime(start.hour, start.minute)
                )
            )
        )
    }

    private fun completeRecyclingProduct(productId: Long) {
        viewModelScope.launch {
            val product = getState().recyclingDetail()?.products
                ?.find { it.product.id == productId }?.product ?: return@launch
            val now = LocalDateTime.now()
            val completed = recyclingRepository.completeRecyclingProduct(
                productId, now.dayOfMonth, now.monthValue, now.year, now.hour, now.minute
            )
            if (completed) showMessage(
                resourceProvider.getString(R.string.snackbar_recycling_complete)
                    .format(listOf(product).toCountText(resourceProvider))
            )
        }
    }

    private fun deleteRecycling() {
        viewModelScope.launch {
            try {
                val item = getState().recyclingDetail() ?: return@launch
                recyclingRepository.deleteRecycling(item.recycling.id)
                showMessage(resourceProvider.getString(R.string.snackbar_recycling_delete).format(item.title))
                sendIntent(WriteOffListIntent.OpenRecyclingDetail(null))
            } catch (_: FeedSourceLocked) {
                sendIntent(WriteOffListIntent.OpenRecyclingDetail(null))
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
        }
    }

    /** Сырьё партии списывается в утиль, неготовая продукция отменяется. */
    private fun disposeRecycling() {
        viewModelScope.launch {
            val item = getState().recyclingDetail() ?: return@launch
            val disposed = recyclingRepository.disposeRecycling(
                item.recycling.id,
                resourceProvider.getString(R.string.recycling_dispose_note)
            )
            if (disposed.isNotEmpty()) showMessage(
                resourceProvider.getString(R.string.snackbar_recycling_dispose)
                    .format(disposed.toIngredientCountText(resourceProvider))
            )
            sendIntent(WriteOffListIntent.OpenRecyclingDetail(null))
        }
    }

    private fun updateIngredientWarehouse(key: Long, name: String, productOrigin: ProductOrigin) {
        viewModelScope.launch {
            val warehouse = if (productOrigin == ProductOrigin.EXPENSES)
                warehouseRepository.getCurrentExpensesProductList(name, _itemIdPT).first()
            else warehouseRepository.getCurrentBalanceProductList(name, _itemIdPT).first()
            onIntent(
                WriteOffListIntent.RecyclingIngredientWarehouse(key, warehouse.build(getState().settings))
            )
        }
    }

    override fun insertTemplate() {
        viewModelScope.launch {
            val domainTemplate = getState().currentProduct.toDomainTemplate()
            templateRepository.insert(domainTemplate)
            yandexMetricRepository.metricalTemplate(domainTemplate)
            loadDataForEntryOrEdit(false, null)

        }
    }

    override fun updateTemplate() {
        viewModelScope.launch {
            templateRepository.update(getState().currentProduct.toDomainTemplate())
            loadDataForEntryOrEdit(false, null)
        }
    }

    override fun deleteTemplate() {
        viewModelScope.launch {
            getState().templatesState.templateToDelete?.let { template ->
                templateRepository.deleteAddTemplateItemById(template.id)
                sendTemplateIntent(TemplateIntent.OpenTemplateDeleteBottomSheet(null))
            }
        }
    }


    private fun loadDataForDetailNomenclatura(title: String?) {
        viewModelScope.launch {
            if (title == null) {
                updateState { state ->
                    state.copy(
                        bottomSheetState = state.bottomSheetState.copy(
                            isOpenGroup = false
                        )
                    )
                }
                return@launch
            }
            val listBriefly = getDetailsName(name = title)
            val currentBriefly =
                mapperToBrieflyItem(title, listBriefly, settings = getState().settings)

            updateState {
                it.copy(
                    bottomSheetState = it.bottomSheetState.copy(
                        isOpenGroup = true,
                    ),
                    detailNomenclatura = it.detailNomenclatura.copy(
                        detail = currentBriefly,
                        productItems = listBriefly
                    )
                )
            }
        }
    }

    override fun loadDataForEntryOrEdit(
        isOpen: Boolean,
        id: Long?,
        isSaveStateForBottomSheet: Boolean,
        isTemplate: Boolean
    ) {
        viewModelScope.launch {
            if (!isOpen) {
                val state =
                    if (isSaveStateForBottomSheet) getState().currentProduct
                    else WriteOffProductState()
                sendIntent(
                    WriteOffListIntent.RefreshEntryBottomSheetState(
                        false, state, isSaveStateForBottomSheet, false
                    )
                )
                return@launch
            }
            if (!isTemplate && id != null && writeOffRepository.isFeedLinked(id)) {
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
                return@launch
            }
            val newState =
                if (!getState().bottomSheetState.isSaveStateForBottomSheet || id != null) {
                    val baseState = loadDataForPickList()

                    when {
                        isTemplate && id == null -> baseState

                        isTemplate && id != null -> {
                            val template =
                                templateRepository.getTemplateItem(id).first()
                                    ?: return@launch
                            baseState.toUiMap23(template)
                        }

                        id == null -> baseState

                        else -> {
                            val addItem = writeOffRepository.getItemWriteOff(id).first()
                            // Сырьё не правится по строке — правим всю переработку
                            addItem.recyclingId?.let {
                                openRecyclingEdit(it)
                                return@launch
                            }
                            baseState.toUi(addItem)
                        }
                    }
                } else getState().currentProduct
            sendIntent(
                WriteOffListIntent.RefreshEntryBottomSheetState(
                    true,
                    newState,
                    isTemplate = isTemplate
                )
            )
            newState.product.productOrigin?.let {
                updateWarehouseUiStateSync(newState.product.title, it)
            }
        }
    }

    private fun updateWarehouseUiState(name: String, productOrigin: ProductOrigin) {
        viewModelScope.launch {
            updateWarehouseUiStateSync(name, productOrigin)
        }
    }

    private suspend fun updateWarehouseUiStateSync(name: String, productOrigin: ProductOrigin) {
        val pair = if (productOrigin == ProductOrigin.EXPENSES)
            warehouseRepository.getCurrentExpensesProductList(name, _itemIdPT).first()
                .build(getState().settings)
        else
            warehouseRepository
                .getCurrentBalanceProductList(name, _itemIdPT).first().build(getState().settings)

        onIntent(WriteOffListIntent.RefreshWarehouseCount(pair))
    }


    override fun recover(domainTemplateTable: DomainTemplateTable) {
        viewModelScope.launch {
            val baseState = loadDataForPickList()
            val currentProduct = baseState.toUiMap23(
                domainTemplateTable,
                isTemplateEntry = true,
                domainTemplateTable.isMultiProjectTemplate
            )
            sendIntent(
                WriteOffListIntent.OpenTemplateBottomSheetClick(true, currentProduct)
            )
            updateWarehouseUiStateSync(
                currentProduct.product.title,
                currentProduct.product.productOrigin ?: ProductOrigin.SALE
            ) //TODO
        }
    }

    override fun loadDataForTemplatesBottomSheet(isOpen: Boolean) {
        viewModelScope.launch {
            if (!isOpen) return@launch
            templateRepository.getAllWriteOffTemplateItems(_itemIdPT)
                .collectLatest { it ->
                    sendTemplateIntent(TemplateIntent.LoadDataForTemplate(it.map { it.toTemplateItemUi() }))
                }
        }
    }

    override fun loadDataForTemplateBottomSheet(
        id: Long,
        qrPayload: QrPayload?
    ) {
        viewModelScope.launch {
            val template =
                templateRepository.getTemplateItem(qrPayload?.itemId ?: id).first()
                    ?: return@launch sendQrCodeIntent(
                        QrCodeIntent.OpenWarningQrCodeBottomSheetClick(
                            true,
                            QrCodeWarningType.LOCAL,
                            qrPayload?.backupData
                        )
                    )

            val baseState = loadDataForPickList()
            val currentProduct = baseState.toUiMap23(template, isTemplateEntry = true)
            sendIntent(WriteOffListIntent.OpenTemplateBottomSheetClick(true, currentProduct))
            updateWarehouseUiStateSync(
                name = currentProduct.product.title,
                productOrigin = currentProduct.product.productOrigin ?: ProductOrigin.SALE //TODO
            )
        }
    }

    override suspend fun loadDataForPickList(id: Long?): WriteOffProductState {
        return coroutineScope {
            val titleDeferred =
                async { writeOffRepository.getItemsWriteOffList(_itemIdPT).first() }
            val categoryDeferred =
                async { writeOffRepository.getItemsCategoryWriteOffList(_itemIdPT).first() }
            val productTitlesDeferred =
                async { addRepository.getItemsTitleAddList(_itemIdPT, false).first() }

            WriteOffProductState(
                product = WriteOffProduct(
                    projectId = _itemIdPT,
                    category = resourceProvider.getString(R.string.support_text_no_category),
                    priceSuffix = getState().settings.currencySuffix
                ),
                pickList = WriteOffPickList(
                    titles = titleDeferred.await(),
                    categories = categoryDeferred.await(),
                    productTitles = productTitlesDeferred.await()
                )
            )
        }
    }

    private fun showSnackbar(productOperation: ProductOperation) {
        val (title, count, countSuffix) =
            if (productOperation == ProductOperation.DELETE) {
                val product = getState().productDetail ?: DomainAddItemDto()
                Triple(product.title, product.count.formatNumber(), product.countSuffix)
            } else {
                val product = getState().currentProduct.product
                Triple(product.title, product.count, product.countSuffix)
            }
        val suffix = resourceProvider.getString(countSuffix.toResId())
        showMessage(
            when (productOperation) {
                ProductOperation.ADD -> resourceProvider.getString(R.string.snackbar_write_off_add)
                    .format(title, count, suffix)

                ProductOperation.EDIT -> resourceProvider.getString(R.string.snackbar_write_off_update)
                    .format(title, count, suffix)

                else -> resourceProvider.getString(R.string.snackbar_write_off_delete)
                    .format(title, count, suffix)
            }
        )
    }

    private fun WriteOffProductState.toUi(
        domain: DomainWriteOffTable
    ): WriteOffProductState {
        val hasIndicators = setOf(domain.animalCountId).any { it != null }
        return copy(
            product = product.copy(
                itemId = domain.id,
                title = domain.title,
                count = domain.count.formatNumber(false),
                countSuffix = domain.countSuffix,
                price = domain.price?.formatNumber(false) ?: "",
                priceAll = domain.priceAll?.formatNumber() ?: "",
                isAutoPrice = domain.priceAll != null,
                category = domain.category
                    ?: resourceProvider.getString(R.string.support_text_no_category),
                date = formatDateToString(
                    domain.day,
                    domain.month,
                    domain.year
                ),
                productOrigin = domain.productOrigin,
                status = domain.status,
                note = domain.note,
                animalCountId = domain.animalCountId,
                hasIndicators = hasIndicators,
                isEntry = false,
            ),
            pickList = pickList.copy(
                suffixList = domain.countSuffix.toSuffixList()
            )
        )
    }

    private fun WriteOffProductState.toUiMap23(
        domain: DomainTemplateTable,
        isTemplateEntry: Boolean = false,
        isMultiProjectTemplate: Boolean = false
    ): WriteOffProductState {

        val category =
            domain.category?.ifBlank { resourceProvider.getString(R.string.support_text_no_category) }
                ?: ""

        return copy(
            product = product.copy(
                itemId = if (isTemplateEntry) product.itemId else domain.id,
                title = domain.title ?: "",
                count = domain.count?.formatNumber(false) ?: "",
                countSuffix = domain.countSuffix ?: Suffix.NO,
                category = category,
                price = domain.price?.formatNumber(false) ?: "",
                priceAll = domain.priceAll?.formatNumber() ?: "",
                isAutoPrice = domain.priceAll != null,
                productOrigin = domain.productOrigin,
                status = domain.writeOffStatus ?: false,
                note = domain.note ?: "",
                projectId = if (isMultiProjectTemplate) _itemIdPT else domain.idPT,
                isEntry = false,
            ),
            template = template.copy(
                name = domain.nameTemplate,
                isTemplate = false,
                isTemplateEntry = isTemplateEntry,
                pin = domain.isPinned,
                activeField = TemplateFieldsState(
                    isTitle = domain.title == null,
                    isCount = domain.count == null,
                    isSuffix = domain.countSuffix == null,
                    isPrice = domain.price == null,
                    isPriceAll = domain.priceAll == null,
                    isCategory = domain.category == null,
                    isDate = domain.isDate,
                    isNote = domain.note == null,
                    isWriteOffStatus = domain.writeOffStatus == null,
                    isMultiProjectTemplate = domain.isMultiProjectTemplate
                )
            ),
            errors = WriteOffError()
        )
    }

    private fun WriteOffProduct.updateForSave(): DomainWriteOffTable {
        val dateList = date.split(".")
        val category = category.trim()
        return DomainWriteOffTable(
            id = itemId,
            title = title.trim(),
            count = count.toConvertDbDouble(),
            countSuffix = countSuffix,
            price = if (price.isBlank() || price == "0") null else price.toConvertDbDouble(),
            priceAll = if (price.isBlank() || price == "0") null else if (isAutoPrice) priceAll.toConvertDbDouble() else null,
            priceSuffix = if (price.isBlank()) null else priceSuffix,
            category = if (category.contains(resourceProvider.getString(R.string.support_text_no_category)) || category.isEmpty())
                null else category,
            productOrigin = productOrigin,
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            note = note.trim(),
            status = status,
            animalCountId = animalCountId,
            idPT = _itemIdPT,
        )
    }

    private fun WriteOffProductState.toDomainTemplate(): DomainTemplateTable {
        val activeField = template.activeField
        return DomainTemplateTable(
            id = product.itemId,
            templateType = TemplateType.WRITE_OFF,
            nameTemplate = template.name.trim(),
            title = if (activeField.isTitle) null else product.title.trim(),
            count = if (activeField.isCount) null else product.count.toConvertDbDouble(),
            countSuffix = if (activeField.isSuffix) null else product.countSuffix,
            price = if (activeField.isPrice) null else product.price.toConvertZeroDouble(),
            priceAll = when {
                !activeField.isPrice && product.isAutoPrice && product.price.isNotBlank() ->
                    if (activeField.isCount) 0.0 else product.priceAll.toConvertDbDouble()

                else -> null
            },
            priceSuffix = product.priceSuffix,
            category = if (activeField.isCategory) null else product.category.trim(),
            isDate = activeField.isDate,
            note = if (activeField.isNote) null else product.note.trim(),
            writeOffStatus = if (activeField.isWriteOffStatus) null else product.status,
            productOrigin = if (activeField.isTitle) null else product.productOrigin,
            idPT = _itemIdPT,
            isPinned = template.pin,
            isMultiProjectTemplate = activeField.isMultiProjectTemplate
        )
    }

    private fun DomainWriteOffTemplateDto.toTemplateItemUi(): TemplateItem {
        val suffix = priceSuffix?.let { resourceProvider.getString(it.toResId()) }
        val description = listOfNotNull(
            title?.takeIf { it.isNotBlank() },
            count?.formatNumber(),
            countSuffix?.let { resourceProvider.getString(it.toResId()) },
            price?.let { "${it.formatNumber()} $suffix".trim() },
            priceAll?.let { if (it != 0.0) "${it.formatNumber()} $suffix".trim() else null },
            category?.takeIf { !it.contains(resourceProvider.getString(R.string.support_text_no_category)) && it.isNotBlank() },
            writeOffStatus?.let {
                resourceProvider.getString(
                    if (it) R.string.ration_button_own_needs
                    else R.string.ration_button_disposal
                )
            },
            note?.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        return TemplateItem(
            id = id,
            name = nameTemplate,
            description = description,
            isPinned = isPinned,
            isMultiProject = isMultiProject
        )
    }
}

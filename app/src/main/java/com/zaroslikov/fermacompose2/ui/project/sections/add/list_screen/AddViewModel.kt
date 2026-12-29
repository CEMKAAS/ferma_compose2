package com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen

import com.zaroslikov.domain.repository.FeedSourceLocked
import com.zaroslikov.domain.repository.RecyclingRepository
import com.zaroslikov.fermacompose2.supportFun.nowIso
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toCountText
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toIngredientCountText
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toRecyclingItem
import java.time.LocalDateTime
import android.util.Log
import com.zaroslikov.domain.repository.FeedRepository
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.DomainAddTable
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.TemplateType
import com.zaroslikov.domain.models.enums.supportUi.ProductOperation
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.models.table.template.DomainTemplateTable
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.AppSettingsRepository
import com.zaroslikov.domain.repository.ProjectRepository
import com.zaroslikov.domain.repository.SettingsRepository
import com.zaroslikov.domain.repository.WarehouseRepository
import com.zaroslikov.domain.repository.template.TemplateRepository
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.base.intent.QrCodeIntent
import com.zaroslikov.fermacompose2.base.intent.TemplateIntent
import com.zaroslikov.fermacompose2.base.viewModel.EntryNewViewModel3
import com.zaroslikov.fermacompose2.utils.QrGenerator
import com.zaroslikov.fermacompose2.supportFun.YandexMetricRepository
import com.zaroslikov.fermacompose2.supportFun.build
import com.zaroslikov.fermacompose2.supportFun.formatDateToString
import com.zaroslikov.fermacompose2.supportFun.toConvertDbDouble
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.QrCodeWarningType
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.mapperToBrieflyItem
import com.zaroslikov.fermacompose2.utils.QrNavigationManager
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.collections.component1
import kotlin.collections.component2

@HiltViewModel
class AddViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    feedRepository: FeedRepository,
    private val qrGenerator: QrGenerator,
    private val addRepository: AddRepository,
    private val resourceProvider: ResourceProvider,
    private val animalRepository: AnimalRepository,
    private val qrNavigationManager: QrNavigationManager,
    private val warehouseRepository: WarehouseRepository,
    private val settingsRepository: SettingsRepository,
    private val projectRepository: ProjectRepository,
    private val templateRepository: TemplateRepository,
    private val yandexMetricRepository: YandexMetricRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val recyclingRepository: RecyclingRepository
) : EntryNewViewModel3<AddListState, AddListIntent, AddListReduce>(
    initialState = AddListState(),
    reducer = AddListReduce(resourceProvider),
    qrGenerator = qrGenerator,
    resourceProvider = resourceProvider,
    projectRepository = projectRepository,
    qrNavigationManager = qrNavigationManager,
    templateRepository = templateRepository,
    appSettingsRepository = appSettingsRepository
) {
    private val _itemIdPT: Long = checkNotNull(savedStateHandle[HomeDestination.itemIdArg])

    val feed = feedRepository.observe(_itemIdPT)

    init {
        // Продукция из переработки, чья дата готовности наступила, поступает в список
        viewModelScope.launch { recyclingRepository.completeDueRecycling(nowIso(), _itemIdPT) }
        loadData()
        loadRecycling()
        loadTemplate(TemplateType.ADD)
    }

    override fun onIntent(intent: AddListIntent) {
        sendIntent(intent)
        when (intent) {
            is AddListIntent.LoadDataForDetailNomenclatura ->
                loadDataForDetailNomenclatura(intent.title)

            is AddListIntent.OpenBottomSheetEntry ->
                loadDataForEntryOrEdit(intent.isOpen, intent.id, intent.isSaveStateForBottomSheet)

            is AddListIntent.TitleChanged -> updateWarehouseUiState(intent.value)
            is AddListIntent.TitleAndSuffix -> updateWarehouseUiState(intent.pair.first)

            is AddListIntent.CompleteRecyclingProduct -> completeRecyclingProduct(intent.productId)
            AddListIntent.DeleteRecycling -> deleteRecycling()

            AddListIntent.Insert -> insert()
            AddListIntent.Update -> update()
            is AddListIntent.Delete -> delete()

            else -> Unit
        }
    }

    override fun onQrCodeIntent(intent: QrCodeIntent) {
        sendQrCodeIntent(intent)
        when (intent) {
            is QrCodeIntent.CreateQrCodeClick -> generateQrCode(intent.value)
            is QrCodeIntent.RecoverClick -> recover(intent.value)
            is QrCodeIntent.QrDetected -> qrScanner(intent.value, TemplateType.ADD, _itemIdPT)
            else -> Unit
        }
    }

    override fun loadData() {
        viewModelScope.launch {
            val isArchive = projectRepository.getIsArchiveProject(_itemIdPT).first()
            combine(
                addRepository.getAllItems(_itemIdPT),
                settingsRepository.getSettings(_itemIdPT)
            ) { addList, settings ->
                val brieflyList = brieflyList(addList, settings)
                Triple(addList, brieflyList, settings)
            }.collectLatest { (addList, briefly, settings) ->
                sendIntent(
                    AddListIntent.LoadData(
                        _itemIdPT,
                        addList,
                        briefly,
                        settings,
                        false,
                        isArchive
                    )
                )
            }
        }
    }

    private fun loadRecycling() {
        viewModelScope.launch {
            recyclingRepository.getRecyclingList(_itemIdPT).collectLatest { list ->
                sendIntent(AddListIntent.RecyclingLoaded(list.map { it.toRecyclingItem() }))
            }
        }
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
            // В деталях был только этот товар — он ушёл на склад, шторке больше нечего показывать
            sendIntent(AddListIntent.OpenRecyclingDetail(null))
        }
    }

    private fun deleteRecycling() {
        viewModelScope.launch {
            try {
                val item = getState().recyclingDetail() ?: return@launch
                // Открыт конкретный товар — удаляется только он, последний товар уводит сырьё в утиль
                val product = item.products
                    .find { it.product.id == getState().recyclingDetailProductId }?.product
                if (product == null) {
                    recyclingRepository.deleteRecycling(item.recycling.id)
                    showMessage(resourceProvider.getString(R.string.snackbar_recycling_delete).format(item.title))
                } else {
                    val disposed = recyclingRepository.deleteRecyclingProduct(
                        product.id,
                        resourceProvider.getString(R.string.recycling_dispose_note)
                    )
                    val count = product.count.formatNumber()
                    val suffix = resourceProvider.getString(product.countSuffix.toResId())
                    showMessage(
                        if (disposed.isEmpty())
                            resourceProvider.getString(R.string.snackbar_recycling_product_delete)
                                .format(product.title, count, suffix)
                        else resourceProvider.getString(R.string.snackbar_recycled_product_delete_dispose)
                            .format(product.title, count, suffix, disposed.toIngredientCountText(resourceProvider))
                    )
                }
                sendIntent(AddListIntent.OpenRecyclingDetail(null))
            } catch (_: FeedSourceLocked) {
                sendIntent(AddListIntent.OpenRecyclingDetail(null))
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
        }
    }

    private fun brieflyList(
        list: List<DomainAddItemDto2>,
        settings: DomainSettings
    ): List<BrieflyItem> {
        return list
            .groupBy { it.title }
            .map { (title, items) ->
                mapperToBrieflyItem(title, items, settings)
            }
    }

    private fun loadDataForDetailNomenclatura(title: String?) {
        viewModelScope.launch {
            if (title == null) return@launch sendIntent(AddListIntent.OpenBottomSheetGroup(false))
            val listBriefly = addRepository.getBrieflyDetailsItemAdd(_itemIdPT, title).first()
            val currentBriefly =
                mapperToBrieflyItem(title, listBriefly, getState().settings)
            sendIntent(AddListIntent.OpenBottomSheetGroup(true, currentBriefly, listBriefly))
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
                    else AddProductState()
                sendIntent(
                    AddListIntent.RefreshEntryBottomSheetState(
                        false, state, isSaveStateForBottomSheet, false
                    )
                )
                return@launch
            }
            if (!isTemplate && id != null) {
                if (openLinkedProduct(id)) return@launch
                if (addRepository.isFeedLinked(id)) {
                    showMessage(resourceProvider.getString(R.string.feed_source_locked))
                    return@launch
                }
            }
            val newState =
                if (!getState().bottomSheetState.isSaveStateForBottomSheet || id != null) {
                    val baseState = loadDataForPickList()
                    when {
                        isTemplate && id == null -> {
                            Log.i("template_entry", "first")
                            baseState
                        }

                        isTemplate && id != null -> {
                            val template =
                                templateRepository.getTemplateItem(id).first()
                                    ?: return@launch
                            val animalName = template.animalId
                                ?.let { addRepository.getAnimalById(it).first() }

                            baseState.toUiMap23(template, animalName = animalName)
                        }

                        id == null -> baseState

                        else -> {
                            val addItem = addRepository.getItem(id).first()
                            baseState.toUiMap22(addItem)
                        }
                    }
                } else getState().currentProduct
            updateWarehouseUiState(newState.product.title)
            sendIntent(
                AddListIntent.RefreshEntryBottomSheetState(
                    true,
                    newState,
                    isTemplate = isTemplate
                )
            )
        }
    }

    private fun updateWarehouseUiState(name: String) {
        viewModelScope.launch {
            updateWarehouseUiStateSync(name)
        }
    }

    override suspend fun loadDataForPickList(id: Long?): AddProductState {
        return coroutineScope {
            val titleDeferred =
                async { addRepository.getItemsTitleAddList(_itemIdPT, true).first() }
            val categoryDeferred =
                async { addRepository.getItemsCategoryAddList(_itemIdPT).first() }
            val animalDeferred = async {
                animalRepository.getItemsAnimalAddList(_itemIdPT).first()
            }
            AddProductState(
                product = AddProduct(
                    projectId = _itemIdPT,
                    category = resourceProvider.getString(R.string.support_text_no_category)
                ),
                pickList = AddPickList(
                    titles = titleDeferred.await(),
                    categories = categoryDeferred.await(),
                    animals = animalDeferred.await()
                )
            )
        }
    }


    override fun loadDataForTemplatesBottomSheet(
        isOpen: Boolean
    ) {
        viewModelScope.launch {
            if (!isOpen) return@launch
            templateRepository.getAllAddTemplateItems(_itemIdPT)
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
            val animalName = template.animalId
                ?.let { addRepository.getAnimalById(it).first() }

            val baseState = loadDataForPickList()
            val currentProduct =
                baseState.toUiMap23(template, isTemplateEntry = true, animalName = animalName)

            sendIntent(AddListIntent.OpenTemplateBottomSheetClick(true, currentProduct))
            updateWarehouseUiStateSync(currentProduct.product.title)

        }
    }

    override fun recover(domainTemplateTable: DomainTemplateTable) {
        viewModelScope.launch {
            val baseState = loadDataForPickList()
            val currentProduct = baseState.toUiMap23(
                domain = domainTemplateTable,
                isTemplateEntry = true,
                isMultiProjectTemplate = domainTemplateTable.isMultiProjectTemplate
            )
            sendIntent(
                AddListIntent.OpenTemplateBottomSheetClick(true, currentProduct)
            )
            updateWarehouseUiStateSync(currentProduct.product.title)
        }
    }

    private suspend fun updateWarehouseUiStateSync(name: String) {
        val pair = warehouseRepository
            .getCurrentBalanceProductList(name, _itemIdPT).first()
            .build(getState().settings)
        onIntent(AddListIntent.RefreshWarehouseCount(pair))
    }

    override fun insert() {
        viewModelScope.launch {
            val currentProduct = getState().currentProduct
            addRepository.insertAdd(currentProduct.toDomainMap())
            yandexMetricRepository.metricAdd(currentProduct)
            if (currentProduct.template.isTemplateEntry)
                sendIntent(AddListIntent.OpenTemplateBottomSheetClick(false))
            else {
                showSnackbar(ProductOperation.ADD)
                loadDataForEntryOrEdit(false, null)
            }
        }
    }

    /** Связь со складом проверяется и до открытия формы, и перед записью старого черновика. */
    private suspend fun openLinkedProduct(addId: Long): Boolean {
        if (!recyclingRepository.isRecycledProduct(addId)) return false
        val batch = recyclingRepository.getRecyclingList(_itemIdPT).first()
            .firstOrNull { row -> row.products.any { it.addId == addId } } ?: return true
        val product = batch.products.first { it.addId == addId }
        val source = batch.toRecyclingItem()
        updateState { it.withBatchDetail(batch.recycling.id, product.id, source) }
        return true
    }

    override fun update() {
        viewModelScope.launch {
            val current = getState().currentProduct
            if (openLinkedProduct(current.product.itemId)) return@launch
            try {
                addRepository.updateAdd(current.toDomainMap())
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
                    // Продукция переработки: удаляется и из партии, единственный товар — сырьё в утиль
                    val disposed = if (recyclingRepository.isRecycledProduct(product.id))
                        recyclingRepository.deleteRecycledProduct(
                            product.id,
                            resourceProvider.getString(R.string.recycling_dispose_note)
                        )
                    else {
                        addRepository.deleteAddById(product.id)
                        emptyList()
                    }
                    if (disposed.isEmpty()) showSnackbar(ProductOperation.DELETE)
                    else showMessage(
                        resourceProvider.getString(R.string.snackbar_recycled_product_delete_dispose).format(
                            product.title,
                            product.count.formatNumber(),
                            resourceProvider.getString(product.countSuffix.toResId()),
                            disposed.toIngredientCountText(resourceProvider)
                        )
                    )
                    sendIntent(AddListIntent.OpenBottomSheetDelete(null))
                }
            } catch (_: FeedSourceLocked) {
                sendIntent(AddListIntent.OpenBottomSheetDelete(null))
                showMessage(resourceProvider.getString(R.string.feed_source_locked))
            }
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
                ProductOperation.ADD -> resourceProvider.getString(R.string.snackbar_product_add)
                    .format(title, count, suffix)

                ProductOperation.EDIT -> resourceProvider.getString(R.string.snackbar_product_update)
                    .format(title, count, suffix)

                else -> resourceProvider.getString(R.string.snackbar_product_delete)
                    .format(title, count, suffix)
            }
        )
    }

    private fun AddProductState.toUiMap22(domain: DomainAddItemDto): AddProductState {
        val isIndicatorsValue = domain.animalCountId != null
        return copy(
            product = product.copy(
                itemId = domain.id,
                title = domain.title,
                count = domain.count.formatNumber(false),
                date = formatDateToString(
                    domain.day,
                    domain.month,
                    domain.year
                ),
                countSuffix = domain.countSuffix,
                category = domain.category
                    ?: resourceProvider.getString(R.string.support_text_no_category),
                selectedAnimalIndex = domain.animalId ?: 0,
                animalId = domain.animalId,
                animalName = domain.nameAnimal ?: "",
                note = domain.note,
                projectId = domain.idPT,
                isEntry = false,
                animalCountId = domain.animalCountId,
                hasIndicators = isIndicatorsValue,
                isRecycled = getState().recyclingItems.any { item ->
                    item.products.any { it.product.addId == domain.id }
                },
            ),
            errors = AddErrors()
        )
    }

    private fun AddProductState.toUiMap23(
        domain: DomainTemplateTable,
        isTemplateEntry: Boolean = false,
        isMultiProjectTemplate: Boolean = false,
        animalName: String? = null,
    ): AddProductState {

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
                selectedAnimalIndex = domain.animalId ?: 0,
                animalName = animalName ?: "",
                animalId = domain.animalId,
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
                    isCategory = domain.category == null,
                    isDate = domain.isDate,
                    isAnimal = domain.animalId == null && domain.animalName == null,
                    isNote = domain.note == null,
                    isMultiProjectTemplate = domain.isMultiProjectTemplate
                )
            ),
            errors = AddErrors()
        )
    }

    private fun AddProductState.toDomainMap(): DomainAddTable {
        val dateList = product.date.split(".")
        val category = product.category.trim()
        return DomainAddTable(
            id = product.itemId,
            title = product.title.trim(),
            count = product.count.toConvertDbDouble(),
            day = dateList[0].toInt(),
            month = dateList[1].toInt(),
            year = dateList[2].toInt(),
            countSuffix = product.countSuffix,
            priceSuffix = getState().settings.currencySuffix,
            category = if (category.contains(resourceProvider.getString(R.string.support_text_no_category)) || category.isEmpty())
                null else category,
            animalId = product.animalId,
            note = product.note.trim(),
            price = 0.0,
            idPT = _itemIdPT,
            animalCountId = product.animalCountId
        )
    }

    private fun AddProductState.toDomainTemplate(): DomainTemplateTable {
        val activeField = template.activeField
        return DomainTemplateTable(
            id = product.itemId,
            templateType = TemplateType.ADD,
            nameTemplate = template.name.trim(),
            title = if (activeField.isTitle) null else product.title.trim(),
            count = if (activeField.isCount) null else product.count.toConvertDbDouble(),
            countSuffix = if (activeField.isSuffix) null else product.countSuffix,
            priceSuffix = getState().settings.currencySuffix,
            isDate = activeField.isDate,
            category = if (activeField.isCategory) null else product.category.trim(),
            animalId = if (activeField.isAnimal || activeField.isMultiProjectTemplate) null else product.animalId,
            animalName = if (activeField.isAnimal || activeField.isMultiProjectTemplate) null else product.animalName.trim(),
            note = if (activeField.isNote) null else product.note.trim(),
            price = 0.0,
            idPT = _itemIdPT,
            isPinned = template.pin,
            isMultiProjectTemplate = activeField.isMultiProjectTemplate
        )
    }
}

fun DomainTemplateTable.toQrPayload(deviceId: String? = null): QrPayload {
    return QrPayload(
        templateType = templateType,
        isMultiProjectTemplate = isMultiProjectTemplate,
        deviceId = deviceId,
        itemId = id,
        idPT = idPT,
        backupData = this
    )
}

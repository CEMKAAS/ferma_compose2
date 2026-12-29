package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.*
import com.zaroslikov.domain.repository.*
import com.zaroslikov.fermacompose2.supportFun.nowIso
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDateTime
import javax.inject.Inject

internal data class ProcessingJournalState(
    val items: List<RecyclingItem>,
    val archived: Boolean,
    val currency: Suffix
)

internal data class ProcessingCatalog(val stock: List<ProcessingStock>, val suggestions: List<String>)

@HiltViewModel
internal class RecyclingViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repository: RecyclingRepository,
    private val projects: ProjectRepository,
    warehouse: WarehouseRepository,
    expenses: ExpensesRepository,
    settings: SettingsRepository
) : ViewModel() {
    private val projectId = checkNotNull(handle.get<Long>(HomeDestination.itemIdArg))
    private val projectSettings = settings.getSettings(projectId).distinctUntilChanged()
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private val clock = flow {
        while (true) {
            val now = LocalDateTime.now()
            emit(now)
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    val journal = combine(
        repository.getRecyclingList(projectId),
        repository.getInterruptedRecycling(projectId),
        projects.getIsArchiveProject(projectId),
        projectSettings,
        clock
    ) { live, interrupted, archive, prefs, now ->
        val withoutSnapshot = live.filter { it.recycling.interruptedAt == null && it.products.isNotEmpty() }
        if (!archive && withoutSnapshot.any { batch -> !batch.isInterrupted && batch.products.any { product ->
                !product.isCompleted && !product.manualReceipt && product.count > 0 &&
                    product.readyDateTime()?.let { it <= now } == true
            } }) repository.completeDueRecycling(nowIso(), projectId)
        ProcessingJournalState(
            (withoutSnapshot + interrupted).distinctBy { it.recycling.id }.map { it.toRecyclingItem(now) },
            archive, prefs.currencySuffix
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    // Склад и цены нужны только при создании партии и приёмке.
    val catalog = combine(
        combine(warehouse.getCurrentBalanceWarehouse(projectId), warehouse.getCurrentExpensesWarehouse(projectId), ::Pair),
        repository.getRecyclingSources(projectId), expenses.getAllExpensesItems(projectId),
        warehouse.getFeedReservations(projectId), projectSettings
    ) { (own, bought), production, purchases, reservations, prefs ->
        ProcessingCatalog(
            processingStock(own, bought, production, purchases, prefs, reservations),
            production.map { it.title }.distinctBy { it.lowercase() }.sorted()
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearError() { error = null }

    private fun write(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                if (projects.getIsArchiveProject(projectId).first()) error = "Проект в архиве"
                else block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.e("Recycling", "Не удалось изменить партию", failure)
                error = "Не удалось сохранить изменения. Проверьте данные и повторите."
            } finally {
                busy = false
            }
        }
    }

    fun create(
        start: LocalDateTime, raw: List<DomainWriteOffTable>, products: List<DomainRecyclingProduct>,
        note: String, onSaved: (Long) -> Unit
    ) = write {
        val batch = DomainRecycling(
            day = start.dayOfMonth, month = start.monthValue, year = start.year, startHour = start.hour,
            startMinute = start.minute, note = note, idPT = projectId
        )
        val id = repository.insertRecyclingFromStock(
            batch, products.map { it.copy(idPT = projectId) }, raw.map { it.copy(idPT = projectId) }, nowIso()
        )
        if (id > 0) onSaved(id) else error = "Остатки изменились. Уточните количество сырья."
    }

    fun receive(id: Long, actual: List<DomainRecyclingProduct>, onSaved: () -> Unit) = write {
        if (repository.receiveRecycling(id, projectId, actual.map { it.copy(idPT = projectId) }, nowIso())) onSaved()
        else error = "Состав партии изменился. Откройте её заново и проверьте количество."
    }

    fun note(id: Long, note: String, onSaved: () -> Unit) = write {
        repository.updateRecyclingNote(id, projectId, note.trim())
        onSaved()
    }

    fun prices(id: Long, prices: Map<Long, Double?>, onSaved: () -> Unit) = write {
        repository.updateRecyclingPrices(id, projectId, prices)
        onSaved()
    }

    fun deadlines(id: Long, outputs: List<DomainRecyclingProduct>, onSaved: () -> Unit) = write {
        repository.updateRecyclingDeadlines(id, projectId, outputs)
        onSaved()
    }

    fun remove(item: RecyclingItem, dispose: Boolean, onRemoved: () -> Unit) = write {
        val batch = item.recycling
        check(batch.idPT == projectId && !item.isInterrupted)
        if (dispose) {
            val raw = repository.disposeRecycling(batch.id, "Переработка прервана · партия № ${batch.id}")
            if (raw.isEmpty()) {
                error = "В партии уже нет продукции в работе."
                return@write
            }
        } else repository.deleteRecycling(batch.id)
        onRemoved()
    }
}

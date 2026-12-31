package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.SectionDialogBars

internal enum class BatchPage {
    JOURNAL, CREATE, CREATED, DETAILS, HISTORY, RECEIVE, RECEIVED, DEADLINES, PRICES, NOTE,
    DELETE, DISPOSE, DELETED, DISPOSED
}

@Composable
internal fun RecyclingScreen(
    linkedBatchId: Long? = null,
    startCreation: Boolean = false,
    dismissLinked: () -> Unit = {},
    viewModel: RecyclingViewModel = hiltViewModel()
) {
    val journal by viewModel.journal.collectAsStateWithLifecycle()
    var page by rememberSaveable(linkedBatchId, startCreation) {
        mutableStateOf(when {
            startCreation -> BatchPage.CREATE
            linkedBatchId != null -> BatchPage.DETAILS
            else -> BatchPage.JOURNAL
        })
    }
    var id by rememberSaveable(linkedBatchId) { mutableLongStateOf(linkedBatchId ?: 0L) }
    var fromHistory by rememberSaveable { mutableStateOf(false) }
    var earlierReceipts by rememberSaveable(id) { mutableStateOf(longArrayOf()) }
    var removed by rememberSaveable(id) { mutableStateOf<RemovalSummary?>(null) }
    val history = rememberSaveableStateHolder()
    fun openCompletedHistory() {
        if (!fromHistory) history.removeState("history")
        page = BatchPage.HISTORY
    }
    fun close() {
        if (linkedBatchId != null || startCreation) dismissLinked()
        else {
            page = BatchPage.JOURNAL
            fromHistory = false
        }
    }
    fun back() {
        if (viewModel.busy) return
        when (page) {
            BatchPage.DETAILS -> if (fromHistory) page = BatchPage.HISTORY else close()
            BatchPage.NOTE, BatchPage.DEADLINES, BatchPage.PRICES, BatchPage.RECEIVE,
            BatchPage.DISPOSE, BatchPage.DELETE, BatchPage.RECEIVED -> page = BatchPage.DETAILS
            else -> close()
        }
    }
    val state = journal
    if (linkedBatchId == null && !startCreation) {
        if (state == null) LoadingProcessing()
        else RecyclingJournal(
            items = state.items.filterNot { it.isInterrupted },
            archived = state.archived, onOpen = { id = it; page = BatchPage.DETAILS },
            onCreate = { page = BatchPage.CREATE }, onHistory = { page = BatchPage.HISTORY }
        )
    }
    if (page == BatchPage.JOURNAL) return

    Dialog(
        onDismissRequest = ::back,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SectionDialogBars()
        Surface(modifier = Modifier.fillMaxSize(), color = fermaColors.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                    if (state == null) {
                        LoadingProcessing()
                        return@Column
                    }
                    @Composable
                    fun WithBatch(content: @Composable (RecyclingItem) -> Unit) {
                        val batch = state.items.findRecycling(id)
                        when {
                            batch != null -> key(id) { content(batch) }
                            page == BatchPage.CREATED || viewModel.busy -> LoadingProcessing()
                            else -> {
                                ProcessingHeader("Переработка", ::close)
                                Box(Modifier.padding(16.dp)) { ProcessingHint("Партия больше недоступна.") }
                            }
                        }
                    }
                    when (page) {
                        BatchPage.JOURNAL -> return@Column
                        BatchPage.CREATE -> {
                            val catalog by viewModel.catalog.collectAsStateWithLifecycle()
                            val data = catalog
                            if (data == null) LoadingProcessing() else RecyclingWizard(
                                data.stock, data.suggestions, state.currency, viewModel.busy, ::close
                            ) { start, raw, outputs, note ->
                                viewModel.create(start, raw, outputs, note) {
                                    id = it
                                    page = BatchPage.CREATED
                                }
                            }
                        }
                        BatchPage.HISTORY -> history.SaveableStateProvider("history") {
                            RecyclingHistory(state.items, { id = it; fromHistory = true; page = BatchPage.DETAILS }, ::close)
                        }
                        BatchPage.DELETED, BatchPage.DISPOSED -> RemovedBatch(
                            id, page == BatchPage.DISPOSED, removed, ::close
                        )
                        BatchPage.CREATED -> WithBatch { batch ->
                            CreatedBatch(batch, ::close, { page = BatchPage.DETAILS }, { page = BatchPage.CREATE })
                        }
                        BatchPage.DETAILS -> WithBatch { batch ->
                            BatchDetails(batch, state.currency, state.archived, ::back) { next ->
                                if (next == BatchPage.HISTORY) openCompletedHistory() else page = next
                            }
                        }
                        BatchPage.RECEIVE -> WithBatch { batch ->
                            val catalog by viewModel.catalog.collectAsStateWithLifecycle()
                            ReceiptForm(batch, catalog?.suggestions.orEmpty(), state.currency, viewModel.busy, ::back) { actual ->
                                viewModel.receive(id, actual) {
                                    earlierReceipts = batch.products.filter { it.product.isCompleted }
                                        .map { it.product.id }.toLongArray()
                                    page = BatchPage.RECEIVED
                                }
                            }
                        }
                        BatchPage.RECEIVED -> WithBatch { batch ->
                            val accepted = batch.products.map { it.product }.filter { it.isCompleted && it.id !in earlierReceipts }
                            if (accepted.isEmpty()) LoadingProcessing()
                            else ReceivedBatch(batch, accepted, state.currency, ::back) {
                                if (batch.products.all { it.product.isCompleted }) openCompletedHistory()
                                else page = BatchPage.DETAILS
                            }
                        }
                        BatchPage.PRICES -> WithBatch { batch ->
                            PriceForm(batch, state.currency, viewModel.busy, ::back) {
                                viewModel.prices(id, it) { page = BatchPage.DETAILS }
                            }
                        }
                        BatchPage.NOTE -> WithBatch { batch ->
                            NoteForm(batch, viewModel.busy, ::back) {
                                viewModel.note(id, it) { page = BatchPage.DETAILS }
                            }
                        }
                        BatchPage.DEADLINES -> WithBatch { batch ->
                            DeadlineForm(batch, viewModel.busy, ::back) {
                                viewModel.deadlines(id, it) { page = BatchPage.DETAILS }
                            }
                        }
                        BatchPage.DELETE, BatchPage.DISPOSE -> WithBatch { batch ->
                            val dispose = page == BatchPage.DISPOSE
                            ConfirmRemoval(batch, dispose, viewModel.busy, ::back) {
                                viewModel.remove(batch, dispose) {
                                    removed = RemovalSummary.from(batch)
                                    page = if (dispose) BatchPage.DISPOSED else BatchPage.DELETED
                                }
                            }
                        }
                    }
                }
            }
        }
        viewModel.error?.let { message ->
            AlertDialog(onDismissRequest = viewModel::clearError, text = { Text(message) },
                confirmButton = { TextButton(viewModel::clearError) { Text("Понятно") } })
        }
    }
}

@Composable
private fun LoadingProcessing() {
    Box(Modifier.fillMaxSize().background(fermaColors.background), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = processingAccent)
    }
}

package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class FeedUi(val state: FeedState, val currency: Suffix, val archived: Boolean)

internal enum class FeedAction { RECIPE, EDIT_RECIPE, ASSIGN, SCHEDULE, RECIPIENTS, GIVE, EDIT_SERVING, DISPOSE, DELETE, DETAILS }

internal data class FeedEditor(val action: FeedAction, val batchId: Long?, val eventId: Long? = null)

@HiltViewModel
internal class FeedViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val feed: FeedRepository,
    settings: SettingsRepository,
    projects: ProjectRepository
) : ViewModel() {
    private val projectId: Long = checkNotNull(handle[HomeDestination.itemIdArg])
    var editor by mutableStateOf<FeedEditor?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    val ui = combine(
        feed.observe(projectId), settings.getSettings(projectId), projects.getIsArchiveProject(projectId)
    ) { state, prefs, archived -> FeedUi(state, prefs.currencySuffix, archived) }
        .catch { error = it.message ?: "Не удалось загрузить корм" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            try {
                feed.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Не удалось обновить остатки"
            }
        }
    }

    fun open(action: FeedAction? = null, batch: FeedBatch? = null, eventId: Long? = null) {
        if (busy) return
        error = null
        editor = action?.let { FeedEditor(it, batch?.id, eventId) }
    }

    // The transaction may return a new id before the observed state receives the new batch.
    suspend fun checkMissing(expected: FeedEditor) {
        val state = feed.observe(projectId).first()
        if (editor == expected && state.batches.none { it.id == expected.batchId }) open()
    }

    private fun submit(block: suspend FeedRepository.() -> Long?) {
        if (busy || ui.value?.archived != false) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                val id = feed.block()
                editor = id?.let { FeedEditor(FeedAction.DETAILS, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Не удалось сохранить изменения"
            } finally {
                busy = false
            }
        }
    }

    fun make(name: String, inputs: List<FeedInput>, currency: Suffix, plan: FeedPlan?) = submit {
        prepare(projectId, name.trim(), inputs, currency, plan)
    }

    suspend fun recipeStock(id: Long): List<FeedStock>? {
        val request = editor
        if (request != FeedEditor(FeedAction.EDIT_RECIPE, id)) return null
        return try {
            feed.recipeStock(projectId, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (editor === request && !busy) {
                editor = FeedEditor(FeedAction.DETAILS, id)
                error = e.message ?: "Не удалось загрузить остатки"
            }
            null
        }
    }

    fun saveRecipe(id: Long, name: String, inputs: List<FeedInput>) = submit {
        editRecipe(projectId, id, name.trim(), inputs)
        id
    }

    fun savePlan(id: Long, plan: FeedPlan) = submit {
        assign(projectId, id, plan)
        id
    }
    fun feedNow(id: Long, parts: List<FeedPortion>, token: String) = submit {
        give(projectId, id, parts, token)
        id
    }
    fun saveServing(batchId: Long, eventId: Long, parts: List<FeedPortion>) = submit {
        editServing(projectId, batchId, eventId, parts)
        null
    }
    fun discard(id: Long, quantity: Double) = submit {
        dispose(projectId, id, quantity)
        null
    }
    fun undo(id: Long) = submit {
        cancel(projectId, id)
        null
    }
}

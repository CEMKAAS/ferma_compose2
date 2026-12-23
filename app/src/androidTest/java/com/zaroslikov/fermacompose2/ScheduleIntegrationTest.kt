package com.zaroslikov.fermacompose2

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.assistant.di.AssistantSpeechModule
import com.zaroslikov.assistant.ui.chat.AssistantChatIntent
import com.zaroslikov.assistant.ui.chat.AssistantChatViewModel
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.domain.models.table.DomainProjectTable
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.todo.domain.model.DomainTodoList
import dagger.hilt.android.EntryPointAccessors
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class ScheduleIntegrationTest {
    @Test fun independentWritesAndUndoThroughRealChat() = runBlocking {
        val deps = EntryPointAccessors.fromApplication(
            InstrumentationRegistry.getInstrumentation().targetContext, ScheduleTestEntryPoint::class.java
        )
        val project = DomainProjectTable(title = "Проверка календаря", date = "01.01.2026")
        val id = deps.projects().insertProjectLong(project)
        check(id > 0)
        val settings = DomainSettings(idPT = id)
        try {
            val settingsId = deps.settings().insertSettingsLong(settings)
            try {
                deps.lists().upsert(DomainTodoList(idPT = id, title = "Ферма"))
                withContext(Dispatchers.Main) {
                    fun openChat() = AssistantChatViewModel(
                        SavedStateHandle(mapOf(AssistantDestination.itemIdPT to id)),
                        deps.engine(), deps.executor(), deps.contextSource(),
                        AssistantSpeechModule.provideSpeechInput(
                            InstrumentationRegistry.getInstrumentation().targetContext, deps.packs()
                        ),
                        deps.chatMemory()
                    )
                    val vm = openChat()
                    try {
                        withTimeout(30_000) { verify(vm, deps, id) }
                    } finally {
                        vm.viewModelScope.cancel()
                    }
                    val reopened = openChat()
                    try {
                        withTimeout(30_000) {
                            val restored = reopened.state.first { !it.isLoading }
                            assertNull(restored.pendingMessageId)
                            assertTrue(restored.messages.none { it.action != null })
                            val results = restored.messages.filter { it.operationId != null }
                            assertEquals(6, results.distinctBy { it.journal to it.operationId }.size)
                            assertEquals(4, results.count { it.journal == Journal.TODO })
                            assertEquals(2, results.count { it.journal == Journal.CALENDAR })
                            results.forEach { reopened.onIntent(AssistantChatIntent.ReceiptShown(it.id)) }
                            reopened.state.first { s -> s.messages.none { it.receiptId != null } }
                            assertTrue(deps.tasks().getProjectTasks(id).first().isEmpty())
                            assertTrue(deps.events().observeEvents(id, YearMonth.from(LocalDate.now().plusDays(1)))
                                .first().isEmpty())
                            reopened.onIntent(AssistantChatIntent.ClearChat)
                        }
                    } finally {
                        reopened.viewModelScope.cancel()
                    }
                    val cleared = openChat()
                    try {
                        val state = withTimeout(10_000) { cleared.state.first { !it.isLoading } }
                        assertEquals(1, state.messages.size)
                        assertNull(state.messages.single().operationId)
                    } finally {
                        cleared.viewModelScope.cancel()
                    }
                }
            } finally {
                deps.settings().deleteSettings(settings.copy(id = settingsId))
            }
        } finally {
            deps.chatMemory().deleteForProject(id)
            deps.calendarBackup().deleteForProject(id)
            deps.todoBackup().deleteForProject(id)
            deps.projects().deleteProject(project.copy(id = id))
        }
    }

    private suspend fun verify(vm: AssistantChatViewModel, deps: ScheduleTestEntryPoint, id: Long) {
        vm.state.first { !it.isLoading }
        val date = LocalDate.now().plusDays(1)
        suspend fun tasks() = deps.tasks().getProjectTasks(id).first()
        suspend fun events() = deps.events().observeEvents(id, YearMonth.from(date)).first()
        suspend fun send(text: String): Long? {
            val size = vm.state.value.messages.size
            vm.onIntent(AssistantChatIntent.Send(text))
            val state = vm.state.first { !it.isThinking && it.messages.size >= size + 2 }
            check(!state.messages.last().isError) { state.messages.last().text }
            return state.pendingMessageId
        }
        suspend fun click(button: Long, undo: Boolean = false) {
            val action = if (undo) AssistantChatIntent.UndoCard(button) else AssistantChatIntent.ConfirmCard(button)
            vm.onIntent(action)
            vm.onIntent(action)
            val state = vm.state.first { s ->
                s.messages.single { it.id == button }.action?.status !in
                    listOf(ActionStatus.UNDOING, ActionStatus.SAVING, ActionStatus.PENDING)
            }
            assertEquals(state.messages.last().text, if (undo) ActionStatus.UNDONE else ActionStatus.SAVED,
                state.messages.single { it.id == button }.action?.status)
        }
        val task = checkNotNull(send("Добавь задачу на завтра: Проверить корм"))
        assertTrue(tasks().isEmpty())
        click(task)
        val row = tasks().single()
        assertEquals(date.toString(), row.item.task.dueDate)
        assertTrue(events().isEmpty())
        val event = checkNotNull(send("Добавь событие завтра в 09:00: Ветеринар"))
        assertTrue(events().isEmpty())
        click(event)
        assertEquals("Ветеринар", events().single().title)
        assertNull(send("Календарь на завтра"))
        val summary = vm.state.value.messages.last().text
        assertTrue(summary, summary.contains("Проверить корм") && summary.contains("Ветеринар"))
        val done = checkNotNull(send("Заверши задачу №${row.id}"))
        click(done)
        assertEquals(true, tasks().single().item.status?.isDone)
        click(done, undo = true)
        assertEquals(false, tasks().single().item.status?.isDone)
        click(event, undo = true)
        assertTrue(events().isEmpty())
        assertEquals(row, tasks().single())
        click(task, undo = true)
        assertTrue(tasks().isEmpty())
    }
}

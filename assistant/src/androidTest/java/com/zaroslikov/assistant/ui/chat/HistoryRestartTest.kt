package com.zaroslikov.assistant.ui.chat

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistoryDatabase
import com.zaroslikov.assistant.engine.AnalyticsService
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.ProjectContextSource
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.FarmOperationRepositoryImpl
import com.zaroslikov.domain.models.enums.Suffix
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

internal fun historyChat(db: AppDatabase, history: HistoryDatabase): AssistantChatViewModel {
    val project = ProjectContext(42, "Ферма", Suffix.RUBLE, NluContext(
        productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES))
    ))
    val engine = RuleBasedAssistantEngine(AnalyticsService(
        unused(), unused(), unused(), unused(), unused(), unused(), unused()
    ))
    return AssistantChatViewModel(
        SavedStateHandle(mapOf(AssistantDestination.itemIdPT to project.idPT)),
        engine, CommandExecutor(FarmOperationRepositoryImpl(db)), ProjectContextSource { project },
        NoSpeech, ChatMemory(history.history())
    )
}

class HistoryRestartTest {
    @Test
    fun processDeathRestoresQuestionAndRecreationDoesNotReplayConfirmedSale() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "receipt-test-${UUID.randomUUID()}.db"
        try {
            runWriterProcess(context, name, withHistory = true)
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            val history = Room.databaseBuilder(context, HistoryDatabase::class.java, "$name.history").build()
            try {
                verifyAfterRestart(db, history)
            } finally {
                history.close()
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
            context.deleteDatabase("$name.history")
        }
    }

    private fun verifyAfterRestart(db: AppDatabase, history: HistoryDatabase) {
        val factory = viewModelFactory { initializer { historyChat(db, history) } }
        fun ComponentActivity.openChat(): AssistantChatViewModel {
            val chat = ViewModelProvider(this, factory)[AssistantChatViewModel::class.java]
            setContent { AssistantChatScreen(navigateBack = {}, viewModel = chat) }
            return chat
        }
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var vm: AssistantChatViewModel
            scenario.onActivity { vm = it.openChat() }
            val button = runBlocking {
                withTimeout(20_000) {
                    val restored = vm.state.first { !it.isLoading }
                    assertEquals(1, restored.messages.count { it.operationId == "before-death" })
                    assertEquals(1, restored.messages.count { it.text == "Продал 10 яиц" })
                    assertTrue(restored.messages.any { it.text.contains("цене") })
                    assertNull(restored.pendingMessageId)
                    withContext(Dispatchers.Main) { vm.onIntent(AssistantChatIntent.Send("По 12 рублей")) }
                    val preview = vm.state.first { !it.isThinking && it.pendingMessageId != null }
                    val id = checkNotNull(preview.pendingMessageId)
                    val card = checkNotNull(preview.messages.single { it.id == id }.action)
                    assertEquals("120 ₽", card.rows.single { it.label == "Сумма" }.value)
                    assertTrue(db.saleDao().getAllSaleItems(42L).first().isEmpty())
                    id
                }
            }
            rotate(scenario)
            scenario.onActivity {
                assertSame(vm, it.openChat())
                assertEquals(button, vm.state.value.pendingMessageId)
                vm.onIntent(AssistantChatIntent.ConfirmCard(button))
            }
            val saved = runBlocking {
                withTimeout(20_000) {
                    vm.state.first { s -> s.messages.any { it.action?.status == ActionStatus.SAVED } &&
                        s.messages.count { it.operationId != null && it.action == null } == 2 }
                }
            }
            rotate(scenario)
            scenario.onActivity {
                assertSame(vm, it.openChat())
                assertNull(vm.state.value.pendingMessageId)
                vm.onIntent(AssistantChatIntent.ConfirmCard(button))
            }
            runBlocking {
                withTimeout(20_000) {
                    vm.state.first { state -> state.messages.last().receiptId == null }
                    assertTrue(withContext(Dispatchers.Main) { vm.awaitHistory() })
                    assertEquals(saved.messages.map { it.id }, vm.state.value.messages.map { it.id })
                    assertEquals(1, db.addDao().getAllAddTableForExport().first().size)
                    assertEquals(120.0, db.saleDao().getAllSaleItems(42L).first().single().priceAll!!, 0.0)
                }
            }
        }
    }

    private fun rotate(scenario: ActivityScenario<ComponentActivity>) {
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val resumed = CountDownLatch(1)
        lateinit var callback: ActivityLifecycleCallback
        scenario.onActivity { before ->
            val initial = before.resources.configuration.orientation
            callback = ActivityLifecycleCallback { activity, stage ->
                if (activity !== before && activity is ComponentActivity && stage == Stage.RESUMED &&
                    activity.resources.configuration.orientation != initial) resumed.countDown()
            }
            monitor.addLifecycleCallback(callback)
            before.requestedOrientation = if (initial == Configuration.ORIENTATION_PORTRAIT)
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        try {
            assertTrue("Экран не повернулся", resumed.await(15, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        } finally {
            monitor.removeLifecycleCallback(callback)
        }
    }
}

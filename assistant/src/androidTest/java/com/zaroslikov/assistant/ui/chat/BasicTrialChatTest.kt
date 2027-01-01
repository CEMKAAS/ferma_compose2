package com.zaroslikov.assistant.ui.chat

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.data.history.ChatHistory
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistorySnapshot
import com.zaroslikov.assistant.engine.AnalyticsService
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.RecordReader
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.speech.SpeechInput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.assistant.ui.navigation.AssistantDestination
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmOperationRepository
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

/** Экран и обработчик настоящие, история и все записи живут только в рамках одного теста. */
class BasicTrialChatTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var vm: AssistantChatViewModel
    private val farm = TestFarm()
    private val today = LocalDate.of(2027, 1, 1)

    private fun open(basic: Boolean = true) {
        val project = ProjectContext(271L, "Луговое", Suffix.RUBLE, NluContext(
            productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Зерно", Suffix.KILOGRAM)),
            today = today
        ))
        val reader = RecordReader(unused(), unused(), unused(), unused(), unused(), unused(), unused(), unused())
        val analytics = AnalyticsService(unused(), unused(), unused(), unused(), unused(), unused(), unused())
        compose.runOnUiThread {
            vm = AssistantChatViewModel(
                SavedStateHandle(mapOf(AssistantDestination.itemIdPT to project.idPT, "basicTrial" to basic)),
                RuleBasedAssistantEngine(analytics),
                CommandExecutor(farm, reader = reader, now = { 100L }),
                { id -> check(id == project.idPT); project },
                NoSpeech, ChatMemory(Memory())
            )
        }
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) { AssistantChatScreen(navigateBack = {}, viewModel = vm) }
        }
        compose.waitUntil(15_000) { !vm.state.value.isLoading }
        compose.onNodeWithContentDescription("Отправить").assertIsDisplayed()
    }

    @After fun close() {
        if (::vm.isInitialized) compose.runOnUiThread { vm.viewModelScope.cancel() }
    }

    @Test fun menuHintsOnlyFillDraftAndProductionCanBeCancelled() {
        open(basic = false)
        compose.onNodeWithContentDescription("Меню").performClick()
        compose.onNodeWithText("Базовые команды").performClick()
        compose.waitUntil(10_000) { vm.state.value.messages.any { "Продукция" in it.suggestions } }
        compose.onNodeWithText("Напишите сообщение…", useUnmergedTree = true).assertIsDisplayed()
        val initial = vm.state.value.messages
        for (hint in listOf("Покупка", "Продажа", "Продукция")) {
            visible(hint).performClick()
            compose.onNode(hasSetTextAction()).assertTextContains("$hint: ")
            assertEquals(initial, vm.state.value.messages)
            assertFalse(vm.state.value.isThinking)
            assertTrue(farm.writes.isEmpty())
        }
        capture("basic271-hints.png")
        val id = send("30 яиц")
        visible("Продукция: Яйца")
        visible("30 шт")
        cancel(id)
    }

    @Test fun editUnitSaleRequiresFreshConfirmationAndRecalculatesTotal() {
        open()
        visible("Продажа").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("Продажа: ")
        val original = send("10 яиц по 12 рублей")
        visible("12 ₽")
        visible("120 ₽")
        visible("Изменить").performClick()
        compose.onNodeWithText("Изменить запись").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("10")).performScrollTo().performTextReplacement("8")
        compose.onNodeWithText("Сохранить").performScrollTo().assertIsEnabled().performClick()
        val current = pending(previous = original)
        assertEquals(ActionStatus.CANCELLED, status(original))
        visible("8 шт")
        visible("96 ₽")
        compose.runOnIdle { vm.onIntent(AssistantChatIntent.ConfirmCard(original)) }
        assertEquals(current, vm.state.value.pendingMessageId)
        assertTrue(farm.writes.isEmpty())
        visible("Записать")
        capture("basic271-edited.png")
        visible("Записать").performClick()
        compose.waitUntil(15_000) { status(current) == ActionStatus.SAVED }
        visible("Записано")
        val operation = farm.writes.single()
        assertEquals(FarmScope(271L, Suffix.RUBLE), operation.scope)
        val sale = operation.change as FarmChange.Sale
        assertEquals("Яйца", sale.title)
        assertEquals(ProductOrigin.ADD, sale.origin)
        assertEquals(today, sale.date)
        assertEquals(Suffix.PIECES, sale.suffix)
        assertTrue(sale.perUnit)
        assertEquals(8.0, sale.count.toDouble(), 0.0)
        assertEquals(12.0, sale.price.toDouble(), 0.0)
        assertEquals(96.0, sale.total.toDouble(), 0.0)
    }

    @Test fun freeTextTotalIsNotMultipliedAndCancellationRetiresButton() {
        open()
        val id = send("Продал 10 яиц за 120 рублей всего")
        visible("Продажа: Яйца")
        visible("10 шт")
        visible("Цена за шт")
        visible("12 ₽")
        visible("120 ₽")
        cancel(id)
    }

    @Test fun purchaseNeedsQuantityAndCategoryEvenWithExplicitTotal() {
        open()
        visible("Покупка").performClick()
        val original = send("20 кг зерна за 800 рублей")
        visible("Расход: Зерно")
        visible("20 кг")
        visible("800 ₽")
        visible("Корма")
        capture("basic271-purchase.png")
        visible("Изменить").performClick()
        val save = compose.onNodeWithText("Сохранить")
        val count = compose.onNode(hasSetTextAction() and hasText("Количество"))
        count.performScrollTo().assertTextContains("20").performTextReplacement("")
        save.performScrollTo().assertIsNotEnabled()
        count.performScrollTo().assertTextContains("Заполните поле").performTextReplacement("25")
        save.performScrollTo().assertIsEnabled()
        compose.onNode(hasSetTextAction() and hasText("Корма")).performScrollTo().performTextReplacement("")
        save.performScrollTo().assertIsNotEnabled()
        assertEquals(original, vm.state.value.pendingMessageId)
        assertTrue(farm.writes.isEmpty())
    }

    private fun visible(text: String) = compose.run {
        // Автопрокрутка после ответа и изменение высоты клавиатуры заканчиваются независимо.
        // Дожидаемся видимой строки в текущем размере списка, затем проверяем её ещё раз.
        val list = onNode(hasScrollToIndexAction())
        val item = onNodeWithText(text)
        waitForIdle()
        waitUntil(10_000) {
            if (!item.isDisplayed()) {
                list.performScrollToNode(hasText(text))
                item.performScrollTo()
            }
            item.isDisplayed()
        }
        item.assertIsDisplayed()
    }

    private fun send(text: String): Long {
        val expected = vm.state.value.input + text
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput(text)
        input.assertTextContains(expected)
        compose.onNodeWithContentDescription("Отправить").assertIsEnabled().performClick()
        return pending(previous = null)
    }

    private fun pending(previous: Long?): Long {
        compose.waitUntil(15_000) {
            val state = vm.state.value
            !state.isThinking && state.pendingMessageId != null && state.pendingMessageId != previous
        }
        visible("Записать")
        assertTrue(farm.writes.isEmpty())
        return checkNotNull(vm.state.value.pendingMessageId)
    }

    private fun status(id: Long) = vm.state.value.messages.firstOrNull { it.id == id }?.action?.status

    private fun cancel(id: Long) {
        visible("Отмена").performClick()
        compose.waitUntil(10_000) { status(id) == ActionStatus.CANCELLED }
        visible("Отменено")
        compose.onNodeWithText("Записать").assertDoesNotExist()
        compose.runOnIdle { vm.onIntent(AssistantChatIntent.ConfirmCard(id)) }
        assertEquals(null, vm.state.value.pendingMessageId)
        assertTrue(farm.writes.isEmpty())
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("basic271Screens") != "true") return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        cache.resolve(name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private class TestFarm : FarmOperationRepository {
        val writes = CopyOnWriteArrayList<FarmOperation>()
        override suspend fun snapshot(scope: FarmScope, change: FarmChange) = "memory"
        override suspend fun commit(operation: FarmOperation): FarmReceipt {
            writes.add(operation)
            return FarmReceipt(operation.operationId, operation.scope.projectId, operation.change.tool,
                operation.payloadHash(), saleId = 83L)
        }
        override suspend fun receipt(projectId: Long, operationId: String): FarmReceipt? = null
        override suspend fun unreported(projectId: Long) = emptyList<FarmReceipt>()
        override suspend fun acknowledge(projectId: Long, operationId: String) = Unit
    }

    private class Memory : ChatHistory {
        private var disk = HistorySnapshot("session", emptyList(), null)
        override suspend fun open(projectId: Long) = disk
        override suspend fun save(projectId: Long, lease: String, messages: List<String?>, context: String?): Boolean {
            if (disk.lease != lease) return false
            disk = HistorySnapshot(lease, messages.mapIndexed { i, value -> value ?: disk.messages[i] }, context)
            return true
        }
        override suspend fun clear(projectId: Long, lease: String, nextLease: String): Boolean {
            if (disk.lease != lease) return false
            disk = HistorySnapshot(nextLease, emptyList(), null)
            return true
        }
        override suspend fun deleteForProject(projectId: Long) = clearAll()
        override suspend fun clearAll() { disk = HistorySnapshot("session", emptyList(), null) }
    }

    private object NoSpeech : SpeechInput {
        override val state = MutableStateFlow<SpeechState>(SpeechState.Idle)
        override fun isAvailable() = false
        override fun start(): Unit = error("Микрофон не используется")
        override fun stop() = Unit
        override fun cancel() = Unit
        override fun consume() = Unit
        override fun release() = Unit
    }

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("Неожиданный вызов " + method.name)
        } as T
}

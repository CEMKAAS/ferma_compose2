package com.zaroslikov.assistant.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zaroslikov.assistant.data.history.ChatHistory
import com.zaroslikov.assistant.data.history.ChatMemory
import com.zaroslikov.assistant.data.history.HistorySnapshot
import com.zaroslikov.assistant.engine.AnalyticsService
import com.zaroslikov.assistant.engine.CommandExecutor
import com.zaroslikov.assistant.engine.ProjectContext
import com.zaroslikov.assistant.engine.RecordReader
import com.zaroslikov.assistant.engine.RuleBasedAssistantEngine
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.ChatAuthor
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.speech.SpeechInput
import com.zaroslikov.assistant.speech.SpeechState
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmOperationRepository
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.ui.chat.AssistantChatIntent.*
import com.zaroslikov.domain.models.enums.ProductOrigin
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.util.concurrent.Executors

/** Один и тот же путь от ввода до тестового исполнителя для двух версий чата. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(Parameterized::class)
class ExecutionProbe(private val mode: String) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf("full", "trial")
    }

    private val basic = mode == "trial"
    @get:Rule val testName = TestName()
    private val today = LocalDate.of(2027, 1, 1)
    private var project = 271L
    private val sink = Spy()
    private val unitSale = "Продал 10 яиц по 12 рублей"
    private val totalSale = "Продал 10 яиц за 120 рублей всего"

    @Test fun unitPriceDoubleTap() = sale(perUnit = true, edit = false)
    @Test fun totalPriceDoubleTap() = sale(perUnit = false, edit = false)
    @Test fun editCountKeepsUnitPrice() = sale(perUnit = true, edit = true)
    @Test fun editCountKeepsTotal() = sale(perUnit = false, edit = true)

    private fun sale(perUnit: Boolean, edit: Boolean) = chat {
        val first = send(if (perUnit) unitSale else totalSale)
        val current = if (edit) editCount(first) else first
        val quantity = if (edit) 8 else 10
        val rate = if (edit && !perUnit) 15 else 12
        val sum = if (edit && perUnit) 96 else 120
        val rows = preview(current, "Продажа: Яйца", "$quantity шт")
        assertEquals("$rate ₽", rows["Цена за шт"])
        assertEquals("$sum ₽", rows["Сумма"])
        assertEquals("Свой", rows["Товар"])
        val change = doubleTap(current) as FarmChange.Sale
        assertEquals("Яйца", change.title)
        assertEquals(ProductOrigin.ADD, change.origin)
        assertEquals(today, change.date)
        assertEquals(Suffix.PIECES, change.suffix)
        assertEquals(perUnit, change.perUnit)
        assertEquals(quantity.toDouble(), change.count.toDouble(), 0.0)
        assertEquals(rate.toDouble(), change.price.toDouble(), 0.0)
        assertEquals(sum.toDouble(), change.total.toDouble(), 0.0)
    }

    @Test fun staleButtonAfterEdit() = chat {
        val old = send(unitSale)
        val current = editCount(old)
        repeat(2) { onIntent(ConfirmCard(old)) }
        assertTrue(awaitHistory())
        preview(current, "Продажа: Яйца", "8 шт")
        assertEquals(ActionStatus.CANCELLED, card(old).status)
    }

    @Test fun currentDoubleTapAfterStaleButton() = chat {
        val old = send(unitSale)
        val current = editCount(old)
        onIntent(ConfirmCard(old))
        assertTrue(awaitHistory())
        assertEquals(ActionStatus.CANCELLED, card(old).status)
        val rows = preview(current, "Продажа: Яйца", "8 шт")
        assertEquals("96 ₽", rows["Сумма"])
        val change = doubleTap(current) as FarmChange.Sale
        assertEquals("Яйца", change.title)
        assertEquals(Suffix.PIECES, change.suffix)
        assertEquals(ProductOrigin.ADD, change.origin)
        assertTrue(change.perUnit)
        assertEquals(today, change.date)
        assertEquals(8.0, change.count.toDouble(), 0.0)
        assertEquals(12.0, change.price.toDouble(), 0.0)
        assertEquals(96.0, change.total.toDouble(), 0.0)
    }

    @Test fun cancelledButton() = chat {
        val id = send(unitSale)
        onIntent(CancelCard(id))
        repeat(2) { onIntent(ConfirmCard(id)) }
        assertTrue(awaitHistory())
        assertNull(state.value.pendingMessageId)
        assertEquals(ActionStatus.CANCELLED, card(id).status)
        assertEquals(1, sink.prepared.size)
        assertEquals(0, sink.calls.size)
    }

    @Test fun changedProjectAtConfirmation() = chat {
        val id = send(unitSale)
        project = 272L
        repeat(2) { onIntent(ConfirmCard(id)) }
        state.first { s -> s.messages.any { it.id == id && it.action?.status != ActionStatus.SAVING } }
        assertTrue(awaitHistory())
        assertNull(state.value.pendingMessageId)
        assertEquals(1, sink.prepared.size)
        assertEquals(ActionStatus.CANCELLED, card(id).status)
        assertEquals(0, sink.calls.size)
    }

    @Test fun collectEggsDoubleTap() = chat {
        val id = send("Собрал 30 яиц")
        preview(id, "Продукция: Яйца", "30 шт")
        val change = doubleTap(id) as FarmChange.Production
        assertEquals(today, change.date)
        assertEquals("Яйца", change.title)
        assertEquals(30.0, change.count.toDouble(), 0.0)
        assertEquals(Suffix.PIECES, change.suffix)
        assertNull(change.animal)
    }

    @Test fun buyGrainDoubleTap() = chat {
        val id = send("Купил 20 кг зерна за 800 рублей")
        val rows = preview(id, "Расход: Зерно", "20 кг")
        assertEquals("800 ₽", rows["Сумма"])
        assertEquals("Корма", rows["Категория"])
        val change = doubleTap(id) as FarmChange.Expense
        assertEquals(today, change.date)
        assertEquals("Зерно", change.title)
        assertEquals("Корма", change.category)
        assertEquals(Suffix.KILOGRAM, change.suffix)
        assertEquals(20.0, change.count.toDouble(), 0.0)
        assertEquals(40.0, change.price.toDouble(), 0.0)
        assertEquals(800.0, change.total.toDouble(), 0.0)
        assertFalse(change.perUnit)
    }

    @Test fun productionSuggestion() = chat {
        val id = suggestion("Добавь 10 литров молока", "Продукция", "30 яиц")
        val title = if (basic) "Яйца" else "Молоко"
        preview(id, "Продукция: $title", if (basic) "30 шт" else "10 л")
        val change = sink.prepared.single() as FarmChange.Production
        assertEquals(title, change.title)
        assertEquals(if (basic) Suffix.PIECES else Suffix.LITERS, change.suffix)
        assertEquals(if (basic) 30.0 else 10.0, change.count.toDouble(), 0.0)
        assertEquals(today, change.date)
        assertNull(change.animal)
    }

    @Test fun saleSuggestion() = chat {
        val id = suggestion("Продал 30 яиц по 10 рублей", "Продажа", "10 яиц по 12 рублей")
        val quantity = if (basic) 10 else 30
        val rate = if (basic) 12 else 10
        val rows = preview(id, "Продажа: Яйца", "$quantity шт")
        assertEquals("$rate ₽", rows["Цена за шт"])
        assertEquals("${quantity * rate} ₽", rows["Сумма"])
        val change = sink.prepared.single() as FarmChange.Sale
        assertEquals("Яйца", change.title)
        assertEquals(Suffix.PIECES, change.suffix)
        assertEquals(ProductOrigin.ADD, change.origin)
        assertTrue(change.perUnit)
        assertEquals(today, change.date)
        assertEquals(quantity.toDouble(), change.count.toDouble(), 0.0)
        assertEquals(rate.toDouble(), change.price.toDouble(), 0.0)
        assertEquals((quantity * rate).toDouble(), change.total.toDouble(), 0.0)
    }

    private suspend fun AssistantChatViewModel.suggestion(example: String, prefix: String, tail: String): Long {
        val before = state.value.messages
        val label = if (basic) prefix else example
        val button = before.last().suggestions.single { it == label }
        onIntent(SuggestionClicked(button))
        if (!basic) return response(before.size, example)
        assertTrue(awaitHistory())
        assertEquals(before, state.value.messages)
        assertEquals("$prefix: ", state.value.input)
        assertFalse(state.value.isThinking)
        assertNull(state.value.pendingMessageId)
        assertTrue(sink.prepared.isEmpty())
        assertTrue(sink.calls.isEmpty())
        return send(state.value.input + tail)
    }

    private suspend fun AssistantChatViewModel.send(text: String): Long {
        val size = state.value.messages.size
        onIntent(InputChanged(text))
        onIntent(Send())
        return response(size, text)
    }

    private suspend fun AssistantChatViewModel.response(size: Int, text: String): Long {
        val result = state.first { !it.isThinking && it.messages.size >= size + 2 }
        assertEquals(basic, result.basicTrial)
        assertEquals(size + 2, result.messages.size)
        assertEquals(ChatAuthor.USER, result.messages[size].author)
        assertEquals(text, result.messages[size].text)
        assertEquals(1, sink.prepared.size)
        assertEquals(0, sink.calls.size)
        return requireNotNull(result.pendingMessageId) { result.messages.last().text }
    }

    private fun AssistantChatViewModel.editCount(id: Long): Long {
        onIntent(EditCard(id))
        onIntent(EditFormChanged(requireNotNull(state.value.editForm).copy(count = "8")))
        onIntent(EditFormSaved)
        assertEquals(2, sink.prepared.size)
        assertEquals(0, sink.calls.size)
        assertEquals(ActionStatus.CANCELLED, card(id).status)
        return requireNotNull(state.value.pendingMessageId).also { assertNotEquals(id, it) }
    }

    private fun AssistantChatViewModel.card(id: Long): ActionCard =
        requireNotNull(state.value.messages.single { it.id == id }.action)

    private fun AssistantChatViewModel.preview(id: Long, title: String, count: String): Map<String, String> {
        assertEquals(0, sink.calls.size)
        assertEquals(id, state.value.pendingMessageId)
        val card = card(id)
        assertEquals(ActionStatus.PENDING, card.status)
        assertEquals(title, card.title)
        val rows = card.rows.associate { it.label to it.value }
        assertEquals(count, rows["Количество"])
        assertEquals("сегодня", rows["Дата"])
        return rows
    }

    private suspend fun AssistantChatViewModel.doubleTap(id: Long): FarmChange {
        val expected = sink.prepared.last()
        assertEquals(0, sink.calls.size)
        repeat(2) { onIntent(ConfirmCard(id)) }
        state.first { s -> s.messages.any { it.id == id && it.action?.status != ActionStatus.SAVING } }
        assertEquals(ActionStatus.SAVED, card(id).status)
        assertTrue(awaitHistory())
        assertEquals(1, sink.calls.size)
        val call = sink.calls.single()
        assertEquals(expected, call.change)
        assertNull(state.value.pendingMessageId)
        assertEquals(FarmScope(271L, Suffix.RUBLE), call.scope)
        return call.change
    }

    private fun chat(block: suspend AssistantChatViewModel.() -> Unit) {
        val products = listOf(KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Зерно", Suffix.KILOGRAM))
        val context = ProjectContext(271L, "Луговое", Suffix.RUBLE, NluContext(productTitles = products, today = today))
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            Dispatchers.setMain(main)
            try {
                runBlocking(main) {
                    val reader = RecordReader(unused(), unused(), unused(), unused(), unused(), unused(), unused(), unused())
                    val analytics = AnalyticsService(unused(), unused(), unused(), unused(), unused(), unused(), unused())
                    val vm = AssistantChatViewModel(
                        SavedStateHandle(mapOf("itemIdPT" to 271L, "basicTrial" to basic)),
                        RuleBasedAssistantEngine(analytics), CommandExecutor(sink, reader = reader, now = { 100L }),
                        { context.copy(idPT = project) }, NoSpeech, ChatMemory(Memory())
                    )
                    try {
                        withTimeout(15_000) {
                            assertEquals(basic, vm.state.first { !it.isLoading }.basicTrial)
                            assertTrue(sink.prepared.isEmpty())
                            assertTrue(sink.calls.isEmpty())
                            vm.block()
                            assertTrue(vm.awaitHistory())
                            assertEquals(basic, vm.state.value.basicTrial)
                        }
                    } finally {
                        vm.viewModelScope.cancel()
                        println("${testName.methodName} mode=$mode project=$project " +
                            "prepared=${sink.prepared} commits=${sink.calls.size} " +
                            "operations=${sink.calls.map { it.scope to it.change }}")
                    }
                }
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private class Spy : FarmOperationRepository {
        val prepared = mutableListOf<FarmChange>()
        val calls = mutableListOf<FarmOperation>()
        private val receipts = mutableListOf<FarmReceipt>()
        override suspend fun snapshot(scope: FarmScope, change: FarmChange): String {
            assertEquals(FarmScope(271L, Suffix.RUBLE), scope)
            if (change !is FarmChange.Undo) prepared += change
            return "memory"
        }
        override suspend fun commit(operation: FarmOperation): FarmReceipt {
            calls += operation
            val change = operation.change
            return FarmReceipt(operation.operationId, operation.scope.projectId, change.tool, operation.payloadHash(),
                addId = 81L.takeIf { change is FarmChange.Production },
                expenseId = 82L.takeIf { change is FarmChange.Expense },
                saleId = 83L.takeIf { change is FarmChange.Sale }).also { receipts += it }
        }
        override suspend fun receipt(projectId: Long, operationId: String) =
            receipts.find { it.projectId == projectId && it.operationId == operationId }
        override suspend fun unreported(projectId: Long) = receipts.filter { it.projectId == projectId }
        override suspend fun acknowledge(projectId: Long, operationId: String) {
            receipts.removeAll { it.projectId == projectId && it.operationId == operationId }
        }
    }

    private class Memory : ChatHistory {
        private var saved = HistorySnapshot("new", emptyList(), null)
        override suspend fun open(projectId: Long) = saved
        override suspend fun save(projectId: Long, lease: String, messages: List<String?>, context: String?): Boolean {
            check(lease == saved.lease)
            saved = HistorySnapshot(lease, messages.mapIndexed { i, value -> value ?: saved.messages[i] }, context)
            return true
        }
        override suspend fun clear(projectId: Long, lease: String, nextLease: String): Boolean = error("Очистка чата")
        override suspend fun deleteForProject(projectId: Long): Unit = error("Удаление истории")
        override suspend fun clearAll(): Unit = error("Очистка истории")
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
            error("Внешнее чтение: " + method.name)
        } as T
}

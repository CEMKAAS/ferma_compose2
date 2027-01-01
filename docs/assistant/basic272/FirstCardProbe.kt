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
import com.zaroslikov.assistant.nlu.ParsedCommand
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.time.LocalDate
import java.util.concurrent.Executors

/** Одинаковый JVM-тест для двух снимков. В этой папке нет эталонов. */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstCardProbe {
    private val dir = File("basic272-run")

    private fun table(name: String, header: String): List<Pair<String, String>> {
        val lines = dir.resolve(name).readLines()
        require(lines.first().removePrefix("\uFEFF") == header && lines.size > 1)
        return lines.drop(1).map { line ->
            val fields = line.split('\t')
            require(fields.size == 2 && fields.none { it.isBlank() })
            fields[0] to fields[1]
        }
    }

    @Test
    fun firstReply() {
        val products = table("catalog.tsv", "title\tsuffix").map { (title, suffix) ->
            KnownProduct(title, Suffix.valueOf(suffix))
        }
        val inputs = table("input.tsv", "id\ttext")
        require(inputs.map { it.first }.distinct().size == inputs.size)
        val context = ProjectContext(271L, "Луговое", Suffix.RUBLE,
            NluContext(productTitles = products, today = LocalDate.of(2027, 1, 1)))
        val full = dir.resolve("raw-full.jsonl").toPath()
        val trial = dir.resolve("raw-trial.jsonl").toPath()
        check(Files.notExists(full) && Files.notExists(trial)) { "Файл результатов уже существует" }
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            Dispatchers.setMain(main)
            try {
                Files.newBufferedWriter(full, Charsets.UTF_8, CREATE_NEW).use { fullWriter ->
                    Files.newBufferedWriter(trial, Charsets.UTF_8, CREATE_NEW).use { trialWriter ->
                        runBlocking(main) {
                            for ((basic, writer) in listOf(false to fullWriter, true to trialWriter)) {
                                for ((id, text) in inputs) {
                                    val result = withTimeout(30_000) { observe(id, text, context, basic) }
                                    writer.write(result.toString())
                                    writer.write("\n")
                                    writer.flush()
                                }
                            }
                        }
                    }
                }
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    private suspend fun observe(id: String, text: String, context: ProjectContext, basic: Boolean): JsonObject {
        val sink = Spy()
        val reader = RecordReader(unused(), unused(), unused(), unused(), unused(), unused(), unused(), unused())
        val actions = CommandExecutor(sink, reader = reader, now = { 100L })
        check(actions.recordsAvailable)
        val analytics = AnalyticsService(unused(), unused(), unused(), unused(), unused(), unused(), unused())
        val vm = AssistantChatViewModel(
            SavedStateHandle(mapOf("itemIdPT" to context.idPT, "basicTrial" to basic)),
            RuleBasedAssistantEngine(analytics), actions,
            { project -> check(project == context.idPT); context },
            NoSpeech, ChatMemory(Memory())
        )
        try {
            val initial = vm.state.first { !it.isLoading }
            check(initial.basicTrial == basic)
            check(initial.messages.none { it.isError || it.action != null })
            vm.onIntent(AssistantChatIntent.InputChanged(text))
            vm.onIntent(AssistantChatIntent.Send())
            val state = vm.state.first { !it.isThinking && it.messages.size >= initial.messages.size + 2 }
            val turn = state.messages.drop(initial.messages.size)
            check(state.basicTrial == basic)
            check(turn.first().author == ChatAuthor.USER && turn.first().text == text.trim())
            val replies = turn.drop(1)
            check(replies.all { it.author == ChatAuthor.ASSISTANT })
            val first = replies.first()
            check(vm.awaitHistory())
            return buildJsonObject {
                put("id", id)
                put("input", turn.first().text)
                put("mode", if (state.basicTrial) "trial" else "full")
                put("projectId", context.idPT)
                put("today", context.nlu.today.toString())
                put("text", first.text)
                put("error", replies.any { it.isError })
                put("replies", replies.size)
                put("cards", replies.count { it.action != null })
                put("pending", state.pendingMessageId == first.id)
                put("card", first.action?.let { card(it) } ?: JsonNull)
                put("prepared", JsonArray(sink.prepared))
                put("commits", sink.commits)
            }
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    private fun card(action: ActionCard) = buildJsonObject {
        put("title", action.title)
        put("status", action.status.name)
        put("rows", JsonArray(action.rows.map { row ->
            buildJsonObject { put("label", row.label); put("value", row.value) }
        }))
        val (rate, total) = when (val c = action.command) {
            is ParsedCommand.AddSale -> c.pricePerUnit to c.priceTotal
            is ParsedCommand.AddExpense -> c.pricePerUnit to c.priceTotal
            else -> null to null
        }
        put("basis", when { rate != null -> "unit"; total != null -> "total"; else -> "-" })
        put("pricePerUnit", rate?.toBigDecimal()?.toPlainString())
        put("priceTotal", total?.toBigDecimal()?.toPlainString())
    }

    private class Spy : FarmOperationRepository {
        val prepared = mutableListOf<JsonObject>()
        var commits = 0

        override suspend fun snapshot(scope: FarmScope, change: FarmChange): String {
            prepared += buildJsonObject {
                put("projectId", scope.projectId)
                put("currency", scope.currency.name)
                put("tool", change.tool)
                fun fields(op: String, title: String, count: BigDecimal, suffix: Suffix, date: LocalDate, note: String) {
                    put("op", op)
                    put("title", title)
                    put("count", count.toPlainString())
                    put("suffix", suffix.name)
                    put("date", date.toString())
                    put("note", note)
                }
                fun money(rate: BigDecimal, sum: BigDecimal, perUnit: Boolean) {
                    put("basis", if (perUnit) "unit" else "total")
                    put("price", rate.toPlainString())
                    put("total", sum.toPlainString())
                }
                when (change) {
                    is FarmChange.Production -> with(change) {
                        fields("production", title, count, suffix, date, note)
                        put("animal", animal?.let { a ->
                            buildJsonObject {
                                put("id", a.id)
                                put("name", a.name)
                                put("type", a.type)
                                put("isGroup", a.isGroup)
                            }
                        } ?: JsonNull)
                        put("basis", "-")
                    }
                    is FarmChange.Sale -> with(change) {
                        fields("sale", title, count, suffix, date, note)
                        money(price, total, perUnit)
                        put("origin", origin.name)
                        put("buyer", buyer)
                    }
                    is FarmChange.Expense -> with(change) {
                        fields("expense", title, count, suffix, date, note)
                        money(price, total, perUnit)
                        put("category", category)
                    }
                    else -> {
                        put("op", "other")
                        put("value", change.toString())
                    }
                }
            }
            return "memory"
        }

        override suspend fun commit(operation: FarmOperation): FarmReceipt {
            commits++
            error("Запись без нажатия кнопки")
        }
        override suspend fun receipt(projectId: Long, operationId: String): FarmReceipt? = null
        override suspend fun unreported(projectId: Long) = emptyList<FarmReceipt>()
        override suspend fun acknowledge(projectId: Long, operationId: String): Unit = error("Нет квитанций")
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

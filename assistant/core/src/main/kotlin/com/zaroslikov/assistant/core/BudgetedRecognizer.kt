package com.zaroslikov.assistant.core

import java.time.LocalDate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class HistoryTurn(val id: Long, val fromUser: Boolean, val text: String)

/** Сводка проверяется по префиксу истории. Не содержит предположений о выполненных действиях. */
data class HistorySummary(val firstId: Long, val lastId: Long, val users: Int, val replies: Int)

/** Обязательная часть всегда передаётся целиком, включая параметры ожидающего уточнения. */
data class PromptInput(
    val rules: String,
    val schema: String,
    val query: String,
    val today: LocalDate,
    val state: DialogueState
)

data class PromptContext(
    val input: PromptInput,
    val results: List<String>,
    val summary: HistorySummary?,
    val history: List<HistoryTurn>
)

/** Токенизатор профиля учитывает специальные токены тем же способом, что и при генерации. */
fun interface PromptTokenizer {
    suspend fun count(prompt: String): Int
}

/**
 * Адаптер альтернативного движка. Шаблон профиля применяется до подсчёта.
 * В генерацию уходит та же строка без дополнительной обёртки или повторной подстановки.
 */
class BudgetedRecognizer(
    contextSize: Int,
    private val maxOutputTokens: Int,
    private val rules: String,
    private val schema: String,
    private val tokenizer: PromptTokenizer,
    private val search: suspend (PromptInput) -> List<String> = { emptyList() },
    private val render: (PromptContext) -> String,
    private val generate: suspend (String, Int) -> Proposal?
) : Recognizer {
    init {
        require(contextSize > 0 && maxOutputTokens > 0)
        require(rules.isNotBlank() && schema.isNotBlank())
    }

    private val limit = contextSize.toLong() - maxOutputTokens - 128

    override suspend fun recognize(request: Request): Answer? {
        val input = PromptInput(rules, schema, request.text, request.today, request.state)
        val history = request.history
        val empty = PromptContext(input, emptyList(), null, emptyList())
        var best = fit(empty) ?: return request.answer(
            request.state.question?.let { Proposal.Ask(it) }
                ?: Proposal.Refuse("Запрос не помещается в контекст. Сократите его или разделите на части."),
            "context_limit"
        )

        // Результаты поступают по убыванию релевантности. Не разрезаем строку посередине объекта.
        val results = search(input)
        var accepted = empty
        for (size in 1..results.size) {
            val candidate = empty.copy(results = results.subList(0, size))
            best = fit(candidate) ?: break
            accepted = candidate
        }

        var users = history.count { it.fromUser }
        for (start in history.size downTo 0) {
            if (history.isEmpty()) break
            val summary = if (start == 0) null else HistorySummary(
                history.first().id, history[start - 1].id, users, start - users
            )
            val candidate = accepted.copy(summary = summary, history = history.subList(start, history.size))
            val prompt = fit(candidate)
            if (prompt != null) best = prompt
            if (start == 0) break
            if (prompt == null) {
                // Для короткой беседы сводка может быть дороже самих реплик.
                if (start <= 2) best = fit(accepted.copy(history = history)) ?: best
                break
            }
            if (history[start - 1].fromUser) users--
        }
        currentCoroutineContext().ensureActive()
        return generate(best, maxOutputTokens)?.let { request.answer(it) }
    }

    private suspend fun fit(context: PromptContext): String? {
        currentCoroutineContext().ensureActive()
        val prompt = render(context)
        val count = tokenizer.count(prompt)
        require(count > 0)
        return prompt.takeIf { count <= limit }
    }
}

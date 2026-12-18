package com.zaroslikov.assistant.data.history

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Clarification
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.core.DialogueState
import com.zaroslikov.assistant.core.Origin
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.model.AnalysisCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.model.ChatAuthor
import com.zaroslikov.assistant.model.ChatMessage
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.assistant.tools.FarmArguments
import com.zaroslikov.assistant.tools.FarmCommands
import com.zaroslikov.assistant.tools.RecordArgs
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Формат истории версионируется отдельно от схемы Room и контракта команд. */
internal object HistoryCodec {
    private const val VERSION = 1

    fun encodeMessage(message: ChatMessage): String = with(message) {
        val card = action?.archive() ?: analysis
        Json.encodeToString(Message.serializer(), Message(
            VERSION, id, author, text, card?.let {
                Card(it.title, it.subtitle, it.rows.map(::row), it.listTitle, it.list.map(::row))
            }, suggestions, isError, receiptId, journal, operationId
        ))
    }

    fun decodeMessage(payload: String): ChatMessage = with(Json.decodeFromString(Message.serializer(), payload)) {
        require(version == VERSION)
        require(receiptId == null || receiptId == operationId && receiptId.isNotBlank())
        require(author == ChatAuthor.ASSISTANT || operationId == null)
        ChatMessage(id, author, text, analysis = card?.let {
            AnalysisCard(it.title, it.subtitle, it.rows.map(Row::restore), it.listTitle, it.list.map(Row::restore))
        }, suggestions = suggestions, isError = isError, receiptId = receiptId, journal = journal, operationId = operationId)
    }

    // В историю попадает только отображение карточки. Нет команды, кнопок и снимка для отмены.
    private fun ActionCard.archive() = AnalysisCard(title, when (status) {
        ActionStatus.PENDING -> "Карточка закрыта без подтверждения"
        ActionStatus.CANCELLED -> "Отменено"
        ActionStatus.SAVING, ActionStatus.UNDOING, ActionStatus.UNKNOWN -> "На момент закрытия результат был неизвестен"
        ActionStatus.SAVED -> "Сохранено"
        ActionStatus.UNDONE -> "Действие отменено"
    }, rows)

    private fun row(value: CardRow) = Row(value.label, value.value)

    @Serializable
    private data class Message(
        val version: Int, val id: Long, val author: ChatAuthor, val text: String,
        val card: Card?, val suggestions: List<String>, val isError: Boolean,
        val receiptId: String?, val journal: Journal, val operationId: String?
    )

    @Serializable
    private data class Card(
        val title: String, val subtitle: String?, val rows: List<Row>, val listTitle: String?, val list: List<Row>
    )

    @Serializable
    private data class Row(val label: String, val value: String) {
        fun restore() = CardRow(label, value)
    }

    fun encodeContext(state: DialogueState): String? = with(state) {
        // Готовые операции с записями требуют нового поиска в целевой БД.
        if (draft?.arguments is RecordArgs || draft == null && question == null && !cancelled) return null
        Json.encodeToString(Context.serializer(), Context(
            VERSION, interpretedOn?.toString(), cancelled, draft?.let { save(it, Access.WRITE) },
            question?.let {
                Question(it.field, it.code, it.question, it.candidates, it.subject?.let { cmd -> save(cmd, Access.READ) })
            }
        ))
    }

    fun decodeContext(payload: String): DialogueState = with(Json.decodeFromString(Context.serializer(), payload)) {
        require(version == VERSION)
        require(if (cancelled) draft == null && question == null && date == null
                else (question != null || draft != null) && date != null)
        DialogueState(
            draft?.restore(Access.WRITE),
            question?.let { Clarification(it.field, it.code, it.text, it.candidates, it.subject?.restore(Access.READ)) },
            cancelled, date?.let(LocalDate::parse)
        )
    }

    @Serializable
    private data class Context(
        val version: Int, val date: String?, val cancelled: Boolean, val draft: Tool?, val question: Question?
    )

    @Serializable
    private data class Question(
        val field: String, val code: String, val text: String, val candidates: List<String>, val subject: Tool?
    )

    private fun save(command: Command, role: Access): Tool = with(command) {
        require(access == role && FarmCommands.accepts(this))
        Tool(name, version, (arguments as FarmArguments).snapshot(), required, missing, ambiguous, origins)
    }

    @Serializable
    private data class Tool(
        val name: String, val version: Int, val args: StoredArgs, val required: Set<String>,
        val missing: Set<String>, val ambiguous: Set<String>, val origins: Map<String, Origin>
    ) {
        fun restore(role: Access): Command {
            val command = Command(name, version, role, args.restore(), required, missing, ambiguous, origins)
            require(FarmCommands.accepts(command))
            return command
        }
    }
}

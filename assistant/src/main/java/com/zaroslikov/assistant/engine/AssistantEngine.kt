package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.AnalysisCard
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Dialogue
import com.zaroslikov.assistant.nlu.Turn

/** Ответ помощника на одну реплику пользователя. */
data class AssistantReply(
    val text: String,
    /** Карточка команды записи (ждёт подтверждения или уже записана). */
    val action: ActionCard? = null,
    val analysis: AnalysisCard? = null,
    val suggestions: List<String> = emptyList(),
    /** При повторе исходный срок подтверждения продолжает действовать. */
    val repeatsCard: Boolean = false
)

/** Адаптер чата. Сессия принадлежит экрану, представление общее для всех распознавателей. */
interface AssistantEngine {
    fun newDialogue(projectId: Long, nowMillis: () -> Long): FarmDialogue
    suspend fun present(turn: Turn, ctx: ProjectContext, state: Dialogue): AssistantReply

    /** Карточка для команды — например, после правки полей пользователем. */
    fun describe(command: ParsedCommand.Write, ctx: ProjectContext): ActionCard

    /** Приветствие при открытии чата. */
    fun greeting(ctx: ProjectContext): AssistantReply
}

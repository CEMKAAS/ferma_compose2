package com.zaroslikov.assistant.core

import java.time.LocalDate

/** Контракт предложений v1. Доступ к репозиториям и право исполнения здесь отсутствуют. */
interface Arguments
/** Варианты ответа на вопрос нельзя передать как самостоятельную команду. */
interface Options : Arguments
enum class Access { READ, WRITE }
enum class Origin { EXPLICIT, EXACT_LOOKUP, FUZZY_LOOKUP, LEXICON, IMPLIED, DEFAULT, INHERITED, UNKNOWN }

data class Command(
    val name: String,
    val version: Int,
    val access: Access,
    val arguments: Arguments,
    val required: Set<String> = emptySet(),
    val missing: Set<String> = emptySet(),
    val ambiguous: Set<String> = emptySet(),
    val origins: Map<String, Origin> = emptyMap()
) {
    val complete get() = missing.isEmpty() && ambiguous.isEmpty()
}

data class Clarification(
    val field: String,
    val code: String,
    val question: String,
    val candidates: List<String> = emptyList(),
    val subject: Command? = null
)

sealed interface Proposal {
    data class Suggest(val command: Command, val correction: Boolean = false) : Proposal
    data class Ask(val clarification: Clarification) : Proposal
    /** Неподдерживаемое действие может содержать подготовленную приложением подсказку. */
    data class Refuse(val explanation: String? = null, val unresolved: Boolean = explanation == null) : Proposal
    data object Cancel : Proposal
    data object Help : Proposal
    /** Текстовое согласие позволяет только снова показать карточку. */
    data object Repeat : Proposal
}

data class DialogueState(
    val draft: Command? = null,
    val question: Clarification? = null,
    val cancelled: Boolean = false,
    val interpretedOn: LocalDate? = null
)

/** Ключ сравнивается по идентичности. Движок не выбирает проект или номер сессии. */
class Request internal constructor(
    val text: String,
    val state: DialogueState,
    val today: LocalDate,
    val history: List<HistoryTurn> = emptyList()
) {
    fun answer(proposal: Proposal, reason: String? = null) = Answer(this, proposal, reason)
}

class Answer internal constructor(internal val request: Request, val proposal: Proposal, val reason: String?)

fun interface Recognizer {
    /** null означает, что движок недоступен. */
    suspend fun recognize(request: Request): Answer?
}

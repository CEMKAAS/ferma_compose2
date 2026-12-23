package com.zaroslikov.assistant.core

import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Input(val today: LocalDate, val router: Router, val history: List<HistoryTurn> = emptyList())

class Preview internal constructor(val version: Long, val command: Command, val started: Long)

/**
 * Один владелец на чат. Все вызовы и возвраты на диспетчере владельца (у экрана Main).
 * Очередь охватывает загрузку контекста, распознавание и подготовку ответа.
 */
class Conversation(
    project: Long,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    var projectId = project
        private set
    var state = DialogueState()
        private set
    var preview: Preview? = null
        private set
    var lastRoute: Route? = null
        private set

    private val queue = Mutex()
    private var generation = 0L
    private var revision = 0L
    private var active: Job? = null
    // Сохраняется и у временно скрытой карточки, например при выборе между командами.
    private var started: Long? = null
    val draftStartedAt: Long? get() = started

    /** Возвращает данные для следующей реплики. Никаких прав на исполнение в снимке нет. */
    fun restore(project: Long, saved: DialogueState, startedAt: Long?): Boolean {
        check(active == null && state == DialogueState() && preview == null)
        if (project != projectId || (saved.draft?.complete == true) != (startedAt != null)) return false
        if (startedAt != null && nowMillis() - startedAt !in 0L until CONFIRMATION_MS) return false
        state = saved
        started = startedAt
        return true
    }

    suspend fun <T> submit(
        text: String,
        prepare: suspend (DialogueState) -> Input,
        onExpiry: () -> Unit = {},
        render: suspend (Decision, DialogueState) -> T
    ): T? {
        val epoch = generation
        return queue.withLock {
            if (epoch != generation) return@withLock null
            try {
                coroutineScope {
                    active = coroutineContext.job
                    if (expire()) onExpiry()
                    val prior = state
                    val input = prepare(prior)
                    coroutineContext.ensureActive()
                    // Дата прежней записи уже есть в параметрах. «Сегодня» в новом запросе
                    // относится к текущему дню, даже если уточнение начато до полуночи.
                    val decision = input.router.route(Request(text, prior, input.today, input.history))
                    coroutineContext.ensureActive()
                    if (generation != epoch) return@coroutineScope null
                    lastRoute = decision.route
                    if (decision.route == Route.STALE) return@coroutineScope null
                    val proposal = decision.proposal
                    val next = when (decision.route) {
                        Route.UNAVAILABLE, Route.TIMEOUT, Route.FAILED, Route.INCOMPATIBLE -> prior
                        else -> transition(prior, proposal, input.today)
                    }
                    val output = render(decision, next)
                    currentCoroutineContext().ensureActive()
                    if (generation != epoch) return@coroutineScope null
                    if (expire()) {
                        onExpiry()
                        return@coroutineScope null
                    }
                    state = next
                    val complete = next.draft?.takeIf { it.complete }
                    started = when {
                        complete == null -> null
                        proposal is Proposal.Suggest && proposal.command.access == Access.WRITE -> nowMillis()
                        else -> started
                    }
                    preview = if (complete != null && (proposal == Proposal.Repeat ||
                            proposal is Proposal.Suggest && proposal.command.access == Access.WRITE)) {
                        Preview(++revision, complete, checkNotNull(started))
                    } else null
                    output
                }
            } finally {
                active = null
            }
        }
    }

    private fun transition(prior: DialogueState, proposal: Proposal, day: LocalDate): DialogueState {
        val draft = prior.draft
        val originalDay = prior.interpretedOn ?: day
        return when {
            proposal == Proposal.Cancel -> DialogueState(cancelled = draft != null)
            proposal is Proposal.Suggest && proposal.command.access == Access.WRITE ->
                DialogueState(draft = proposal.command,
                    interpretedOn = if (proposal.command.name == draft?.name) originalDay else day)
            proposal is Proposal.Ask -> DialogueState(draft, proposal.clarification,
                interpretedOn = if (draft != null) originalDay else day)
            else -> DialogueState(draft = draft, interpretedOn = originalDay.takeIf { draft != null })
        }
    }

    /** Вызывается только после проверки отредактированных полей приложением. */
    fun edit(previous: Preview, command: Command): Preview? {
        if (previous !== preview || active != null || expired(previous) || !command.complete ||
            command.access != Access.WRITE || command.name != previous.command.name ||
            command.version != previous.command.version || command.arguments::class != previous.command.arguments::class
        ) return null
        val now = nowMillis()
        state = state.copy(draft = command, question = null)
        started = now
        return Preview(++revision, command, now).also { preview = it }
    }

    /** Одноразовая проверка актуальной кнопки. Движок не получает этот объект. */
    fun consume(button: Preview): Boolean {
        if (button !== preview || active != null || expired(button)) return false
        clearDraft()
        return true
    }

    fun expired(button: Preview) = nowMillis() - button.started >= CONFIRMATION_MS

    fun expire(): Boolean {
        val start = started ?: return false
        if (nowMillis() - start < CONFIRMATION_MS) return false
        clearDraft()
        return true
    }

    private fun clearDraft() {
        state = DialogueState()
        preview = null
        started = null
    }

    fun reset(project: Long = projectId) {
        generation++
        projectId = project
        clearDraft()
        lastRoute = null
        active?.cancel()
    }

    private companion object {
        const val CONFIRMATION_MS = 5 * 60 * 1000L
    }
}

package com.zaroslikov.assistant.core

import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    private data class Value(val count: Int) : Arguments
    private val sale = Command("demo.add", 1, Access.WRITE, Value(1))
    private val today = LocalDate.of(2026, 12, 17)
    private var now = 0L
    private val session = Conversation(37) { now }
    private fun answer(proposal: Proposal) = Recognizer { it.answer(proposal) }
    private val direct = answer(Proposal.Suggest(sale))
    private val unknown = answer(Proposal.Refuse())
    private fun route(primary: Recognizer = unknown, alternative: Recognizer? = null) =
        Router(primary, alternative, timeoutMillis = 50) { it.name == sale.name && it.version == 1 && it.arguments is Value }

    private suspend fun send(router: Router) =
        session.submit("реплика", { Input(today, router) }) { result, _ -> result }

    @Test fun simpleRequestStaysLocalAndPreviewIsSingleUse() = runTest {
        val result = send(route(direct, Recognizer { error("Не должен вызываться") }))
        assertEquals(Route.LOCAL, result?.route)
        val card = requireNotNull(session.preview)
        assertTrue(session.consume(card))
        assertFalse(session.consume(card))
        assertNull(session.state.draft)
    }

    @Test fun unavailableTimeoutAndExceptionDoNotCreateCards() = runTest {
        assertEquals(Route.NO_PROFILE, send(route())?.route)
        assertEquals(Route.UNAVAILABLE, send(route(alternative = Recognizer { null }))?.route)
        assertEquals(Route.FAILED, send(route(alternative = Recognizer { error("Сбой") }))?.route)
        assertEquals(Route.TIMEOUT, send(route(alternative = Recognizer {
            delay(100)
            it.answer(Proposal.Suggest(sale))
        }))?.route)
        assertNull(session.preview)
    }

    @Test fun duplicateAndWrongVersionAreRejected() = runTest {
        lateinit var old: Answer
        val alternate = Recognizer { request -> request.answer(Proposal.Suggest(sale)).also { old = it } }
        assertEquals(Route.ALTERNATIVE, send(route(alternative = alternate))?.route)
        val first = requireNotNull(session.preview)
        assertTrue(session.consume(first))
        assertNull(send(route(alternative = Recognizer { old })))
        assertEquals(Route.STALE, session.lastRoute)
        assertEquals(Route.INCOMPATIBLE, send(route(alternative = answer(Proposal.Suggest(sale.copy(version = 2)))))?.route)
        assertNull(session.preview)
        assertFalse(session.consume(first))
    }

    @Test fun queuedTurnsSeePriorResultsAndRepetitionsDoNotExtendDeadline() = runTest {
        val first = async { send(route(Recognizer { delay(10); it.answer(Proposal.Suggest(sale)) })) }
        val second = async { send(route(Recognizer {
            assertEquals(sale, it.state.draft)
            assertEquals(today, it.state.interpretedOn)
            now += 299_999
            it.answer(Proposal.Repeat)
        })) }
        first.await()
        second.await()
        val repeated = requireNotNull(session.preview)
        now++
        assertFalse(session.consume(repeated))
        assertTrue(session.expire())
        assertNull(session.state.draft)
    }

    @Test fun expiredHiddenDraftIsReportedBeforeTheNextTurn() = runTest {
        send(route(direct))
        send(route(answer(Proposal.Ask(Clarification("action", "choice", "Уточните действие")))))
        assertNull(session.preview)
        assertEquals(sale, session.state.draft)
        now += 300_000
        var notices = 0
        session.submit("да", {
            assertNull(it.draft)
            assertEquals(1, notices)
            Input(today, route(answer(Proposal.Repeat)))
        }, onExpiry = { notices++ }) { _, _ -> Unit }
        assertNull(session.preview)
        assertNull(session.state.draft)
        assertEquals(1, notices)
    }

    @Test fun staleAnswerCannotReplaceAnOpenQuestionOrItsDraft() = runTest {
        lateinit var old: Answer
        send(route(Recognizer { it.answer(Proposal.Suggest(sale)).also { r -> old = r } }))
        val question = Clarification("unit", "choice", "В каких единицах?")
        send(route(answer(Proposal.Ask(question))))
        val before = session.state
        assertNull(send(route(alternative = Recognizer { old })))
        assertEquals(before, session.state)
        assertEquals(question, session.state.question)
        assertNull(session.preview)
    }

    @Test fun projectChangeDuringRecognitionCancelsEvenANonCooperativeResult() = runTest {
        val started = CompletableDeferred<Unit>()
        val pending = async {
            send(route(alternative = Recognizer {
                started.complete(Unit)
                withContext(NonCancellable) { delay(10) }
                it.answer(Proposal.Suggest(sale))
            }))
        }
        started.await()
        session.reset(42)
        pending.join()
        assertTrue(pending.isCancelled)
        assertEquals(42L, session.projectId)
        assertNull(session.preview)
        assertNull(session.state.draft)
    }

    @Test fun editAndProjectSwitchRetireTheOriginalButton() = runTest {
        send(route(direct))
        val first = requireNotNull(session.preview)
        val edited = session.edit(first, sale.copy(arguments = Value(2)))!!
        assertNotEquals(first.version, edited.version)
        assertFalse(session.consume(first))
        session.reset(42)
        assertFalse(session.consume(edited))
        assertNull(session.state.draft)
        assertEquals(42L, session.projectId)
    }

    @Test fun clearCancelsActiveAndQueuedTurnsEvenIfEngineFinishesLate() = runTest {
        val started = CompletableDeferred<Unit>()
        val pending = async {
            send(route(alternative = Recognizer { request ->
                started.complete(Unit)
                withContext(NonCancellable) { delay(10) }
                request.answer(Proposal.Suggest(sale))
            }))
        }
        started.await()
        val queued = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { send(route(direct)) }
        session.reset()
        pending.join()
        assertTrue(pending.isCancelled)
        assertNull(queued.await())
        assertNull(session.preview)
        assertNull(session.state.draft)
    }
}

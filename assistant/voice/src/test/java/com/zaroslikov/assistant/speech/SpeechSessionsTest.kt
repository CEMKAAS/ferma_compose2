package com.zaroslikov.assistant.speech

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechSessionsTest {
    private fun TestScope.sessions(
        available: Boolean = true,
        run: suspend (AtomicBoolean, suspend (SpeechState) -> Unit) -> String
    ) = sessions(available, SpeechSession { use -> use(SpeechTurn(run)) })

    private fun TestScope.sessions(available: Boolean, session: SpeechSession) =
        SpeechSessions(CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)), { available }, session)

    private class CountingSession : SpeechSession {
        var opens = 0
        var turns = 0
        var closes = 0
        var fail = false

        override suspend fun open(use: suspend (SpeechTurn) -> Unit) {
            opens++
            try {
                use(SpeechTurn { stop, _ ->
                    assertFalse(stop.getAndSet(true))
                    if (fail) throw VoiceFailure(SpeechErrorKind.INTERRUPTED)
                    "фраза ${++turns}"
                })
            } finally {
                closes++
            }
        }
    }

    @Test fun explicitRestartReusesModelAndRenewsTimeoutWithoutRecordingWhileIdle() = runTest {
        val model = CountingSession()
        val input = sessions(true, model)
        input.start()
        runCurrent()
        assertEquals(SpeechState.Result("фраза 1"), input.state.value)
        input.consume()
        // Таймер уже поставлен в очередь на текущий момент, но первым отрабатывает start.
        advanceTimeBy(30_000)
        assertEquals(1, model.turns)
        assertEquals(0, model.closes)
        input.start()
        input.start()
        runCurrent()
        assertEquals(SpeechState.Result("фраза 2"), input.state.value)
        assertEquals(1, model.opens)
        advanceTimeBy(29_999)
        assertEquals(0, model.closes)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, model.closes)
        assertEquals(SpeechState.Result("фраза 2"), input.state.value)
        input.consume()
        input.start()
        runCurrent()
        assertEquals(SpeechState.Result("фраза 3"), input.state.value)
        assertEquals(2, model.opens)
        input.release()
        runCurrent()
        assertEquals(2, model.closes)
    }

    @Test fun resultCollectorCanConsumeAndImmediatelyStartNextTurn() = runTest {
        val model = CountingSession()
        val input = sessions(true, model)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            input.state.collect { state ->
                if (state == SpeechState.Result("фраза 1")) {
                    input.consume()
                    input.start()
                }
            }
        }
        input.start()
        runCurrent()
        assertEquals(SpeechState.Result("фраза 2"), input.state.value)
        assertEquals(1, model.opens)
        assertEquals(2, model.turns)
        input.release()
        runCurrent()
        assertEquals(1, model.closes)
    }

    @Test fun cancelledOrFailedSessionCannotBeReused() = runTest {
        val model = CountingSession()
        val input = sessions(true, model)
        input.start()
        runCurrent()
        input.consume()
        input.cancel()
        input.start()
        runCurrent()
        assertEquals(2, model.opens)
        assertEquals(1, model.closes)
        input.consume()
        model.fail = true
        input.start()
        runCurrent()
        assertEquals(SpeechState.Error(SpeechErrorKind.INTERRUPTED), input.state.value)
        assertEquals(2, model.closes)
        assertEquals(2, model.opens)
    }

    @Test fun earlyCaptureErrorIsNotPublishedAgainAfterRelease() = runTest {
        val release = CompletableDeferred<Unit>()
        val error = SpeechState.Error(SpeechErrorKind.INTERRUPTED)
        val input = sessions { _, publish ->
            publish(error)
            release.await()
            throw VoiceFailure(error.kind)
        }
        input.start()
        runCurrent()
        assertEquals(error, input.state.value)
        input.consume()
        release.complete(Unit)
        runCurrent()
        assertEquals(SpeechState.Idle, input.state.value)
        input.release()
    }

    @Test fun cancelRejectsLateResultAndRestartWaitsForRelease() = runTest {
        val complete = CompletableDeferred<Unit>()
        var calls = 0
        val input = sessions { _, publish ->
            if (++calls == 1) {
                publish(SpeechState.Recognizing)
                withContext(NonCancellable) { complete.await() }
                "старый ответ"
            } else "новый ответ"
        }
        input.start()
        runCurrent()
        assertEquals(SpeechState.Recognizing, input.state.value)
        input.cancel()
        assertEquals(SpeechState.Idle, input.state.value)
        input.start()
        runCurrent()
        input.cancel()
        input.start()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(SpeechState.Preparing, input.state.value)
        complete.complete(Unit)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(SpeechState.Result("новый ответ"), input.state.value)
        input.consume()
        assertEquals(SpeechState.Idle, input.state.value)
    }

    @Test fun stopFlushesOneResultAndDuplicateStartIsIgnored() = runTest {
        val finish = CompletableDeferred<Unit>()
        var calls = 0
        val input = sessions { stop, publish ->
            calls++
            publish(SpeechState.Listening())
            finish.await()
            assertTrue(stop.get())
            publish(SpeechState.Recognizing)
            " молоко "
        }
        input.start()
        input.start()
        runCurrent()
        input.consume()
        assertEquals(SpeechState.Listening(), input.state.value)
        input.stop()
        finish.complete(Unit)
        runCurrent()
        input.start()
        assertEquals(SpeechState.Result("молоко"), input.state.value)
        assertEquals(1, calls)
    }

    @Test fun releaseCancelsCaptureAndBlocksRestart() = runTest {
        var closed = false
        val input = sessions { _, publish ->
            publish(SpeechState.Listening())
            try {
                awaitCancellation()
            } finally {
                closed = true
            }
        }
        input.start()
        runCurrent()
        input.release()
        input.start()
        runCurrent()
        assertTrue(closed)
        assertEquals(SpeechState.Idle, input.state.value)
    }

    @Test fun cancellationDuringPreparationDoesNotOpenMicrophone() = runTest {
        val input = sessions { _, _ -> error("не должно запускаться") }
        input.start()
        input.cancel()
        runCurrent()
        assertEquals(SpeechState.Idle, input.state.value)
    }

    @Test fun noHardwareNoCapture() = runTest {
        val input = sessions(false) { _, _ -> error("нет микрофона") }
        input.start()
        runCurrent()
        assertEquals(SpeechState.Error(SpeechErrorKind.UNAVAILABLE), input.state.value)
    }

    @Test fun emptyTranscriptAndPermissionRevocationAreNotSent() = runTest {
        val blank = sessions { _, _ -> "   " }
        val denied = sessions { _, _ -> throw SecurityException() }
        blank.start()
        denied.start()
        runCurrent()
        assertEquals(SpeechState.Error(SpeechErrorKind.NO_MATCH), blank.state.value)
        assertEquals(SpeechState.Error(SpeechErrorKind.NO_PERMISSION), denied.state.value)
    }

    @Test fun interruptedAndMissingPacksHaveDistinctErrors() = runTest {
        for (kind in listOf(SpeechErrorKind.ASR_PACK, SpeechErrorKind.VAD_PACK, SpeechErrorKind.INTERRUPTED, SpeechErrorKind.BUSY)) {
            val input = sessions { _, _ -> throw VoiceFailure(kind) }
            input.start()
            runCurrent()
            assertEquals(SpeechState.Error(kind), input.state.value)
            input.consume()
            assertEquals(SpeechState.Idle, input.state.value)
        }
    }
}

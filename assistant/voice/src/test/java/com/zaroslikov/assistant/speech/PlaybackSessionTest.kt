package com.zaroslikov.assistant.speech

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackSessionTest {
    @Test fun restartDuringNativeCleanupWaitsForPreviousJob() = runTest {
        val session = PlaybackSession()
        val release = CompletableDeferred<Unit>()
        launch {
            session.run {
                withContext(NonCancellable) { release.await() }
            }
        }
        runCurrent()
        session.cancel()
        var started = false
        launch { session.run { started = true } }
        runCurrent()
        assertFalse(started)
        release.complete(Unit)
        runCurrent()
        assertTrue(started)
    }

    @Test fun noPlaybackWhileCapturingAndNoCaptureUntilOutputIsReleased() = runTest {
        val session = PlaybackSession()
        val release = CompletableDeferred<Unit>()
        var playing = false
        speechDevice.lock()
        val output = launch {
            session.run {
                playing = true
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { release.await() }
                }
            }
        }
        runCurrent()
        assertFalse(playing)
        speechDevice.unlock()
        runCurrent()
        assertTrue(playing)
        session.cancel()
        runCurrent()
        var capturing = false
        launch { speechDevice.withLock { capturing = true } }
        runCurrent()
        assertFalse(capturing)
        release.complete(Unit)
        runCurrent()
        assertTrue(output.isCancelled)
        assertTrue(capturing)
    }

    @Test fun cancelledWaiterCannotPlayLateAndFailureDoesNotLockMicrophone() = runTest {
        val session = PlaybackSession()
        speechDevice.withLock {
            launch { session.run { fail("Отменённая фраза") } }
            runCurrent()
            session.cancel()
        }
        runCurrent()
        try {
            session.run { throw SpeechOutputInterrupted() }
            fail()
        } catch (_: SpeechOutputInterrupted) {
            assertFalse(speechDevice.isLocked)
        }
        var played = false
        session.run { played = true }
        assertTrue(played)
    }

    @Test fun focusCallRouteChangeAndDisconnectStopPlayback() {
        for (cause in listOf("focus", "call", "changed", "disconnected")) {
            val guard = PlaybackGuard()
            guard.check(false, false, null)
            guard.check(false, false, 1)
            guard.check(false, false, 1)
            try {
                guard.check(cause == "focus", cause == "call", when (cause) {
                    "changed" -> 2
                    "disconnected" -> null
                    else -> 1
                })
                fail(cause)
            } catch (_: SpeechOutputInterrupted) {
                // Проверяем тип прерывания отдельно от сбоя пакета.
            }
        }
    }
}

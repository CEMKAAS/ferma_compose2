package com.zaroslikov.assistant.speech

import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackFiles
import com.zaroslikov.assistant.core.PackKind
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

class VoiceCaptureTest {
    private class Fixture : PackAccess, VoiceRuntime {
        val held = mutableSetOf<PackKind>()
        var opens = 0
        var closes = 0
        var detectors = 0
        var released = 0
        var decodes = 0
        var opening: () -> Unit = {}

        override suspend fun status(packId: String, kind: PackKind) = error("лишняя проверка")
        override suspend fun <T> withPack(packId: String, kind: PackKind, use: suspend (PackFiles) -> T): T {
            check(held.add(kind))
            try {
                return use(PackFiles(1, File(packId)))
            } finally {
                if (kind == PackKind.VAD) assertEquals(detectors, released)
                else assertEquals(opens, closes)
                held.remove(kind)
            }
        }

        override fun openAsr(directory: File): VoiceRuntime.Asr {
            opening()
            opens++
            return object : VoiceRuntime.Asr {
                override fun recognize(samples: FloatArray): String {
                    decodes++
                    return "ответ"
                }
                override fun close() { closes++ }
            }
        }

        override fun openVad(directory: File): VoiceRuntime.Vad {
            detectors++
            return object : VoiceRuntime.Vad {
                private var used = false
                override fun isSpeech(frame: FloatArray): Boolean {
                    check(!used)
                    used = true
                    return true
                }
                override fun close() { released++ }
            }
        }

        override fun openTts(directory: File, voice: AssistantVoice) = error("синтез не нужен")
    }

    @Test fun overlapsCaptureAndReusesOnlyRecognizerWithinSession() = runBlocking {
        val fixture = Fixture()
        val captured = CountDownLatch(1)
        fixture.opening = { assertTrue(captured.await(5, TimeUnit.SECONDS)) }
        var checks = 0
        val session = voiceCaptureSession(fixture, {
            assertEquals(setOf(PackKind.ASR, PackKind.VAD), fixture.held)
            checks++
        }, fixture) { vad, _, _ ->
            assertTrue(vad.isSpeech(floatArrayOf()))
            captured.countDown()
            floatArrayOf(1f)
        }
        repeat(2) { index ->
            session.open { turn ->
                repeat(2) {
                    val states = mutableListOf<SpeechState>()
                    assertEquals("ответ", turn.run(AtomicBoolean()) { states.add(it) })
                    assertEquals(listOf(SpeechState.Recognizing), states)
                    assertEquals(setOf(PackKind.ASR), fixture.held)
                    assertEquals(index + 1, fixture.opens)
                    assertEquals(index, fixture.closes)
                }
            }
            assertTrue(fixture.held.isEmpty())
        }
        assertEquals(4, checks)
        assertEquals(4, fixture.detectors)
        assertEquals(4, fixture.decodes)
        assertEquals(2, fixture.closes)
    }

    @Test fun failedOpenStopsCaptureBeforeReleasingVad() = runBlocking {
        val fixture = Fixture()
        val started = CountDownLatch(1)
        val stopped = AtomicBoolean()
        fixture.opening = {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            error("сбой открытия")
        }
        val session = voiceCaptureSession(fixture, {}, fixture) { _, _, _ ->
            started.countDown()
            try {
                awaitCancellation()
            } finally {
                assertEquals(0, fixture.released)
                stopped.set(true)
            }
        }
        try {
            session.open { it.run(AtomicBoolean()) {} }
            fail()
        } catch (e: VoiceFailure) {
            assertEquals(SpeechErrorKind.ASR_PACK, e.kind)
        }
        assertTrue(stopped.get())
        assertTrue(fixture.held.isEmpty())
    }

    @Test fun captureFailureReplacesListeningBeforeNativeOpenReturns() = runBlocking {
        val fixture = Fixture()
        val opening = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        val published = CompletableDeferred<SpeechState.Error>()
        val failure = VoiceFailure(SpeechErrorKind.INTERRUPTED)
        var closed = false
        fixture.opening = {
            opening.complete(Unit)
            assertTrue(finish.await(10, TimeUnit.SECONDS))
        }
        val session = voiceCaptureSession(fixture, {}, fixture) { _, _, publish ->
            opening.await()
            publish(SpeechState.Listening())
            try {
                throw failure
            } finally {
                closed = true
            }
        }
        val job = launch {
            try {
                session.open { turn ->
                    turn.run(AtomicBoolean()) { state ->
                        if (state is SpeechState.Error) {
                            assertTrue(closed)
                            published.complete(state)
                        }
                    }
                }
                fail()
            } catch (e: VoiceFailure) {
                assertSame(failure, e)
            }
        }
        try {
            withTimeout(5000) { opening.await() }
            assertEquals(SpeechState.Error(failure.kind), withTimeoutOrNull(3000) { published.await() })
            assertEquals(setOf(PackKind.ASR, PackKind.VAD), fixture.held)
            assertEquals(0, fixture.released)
        } finally {
            finish.countDown()
        }
        job.join()
        assertEquals(1, fixture.closes)
        assertEquals(1, fixture.released)
        assertEquals(0, fixture.decodes)
        assertTrue(fixture.held.isEmpty())
    }

    @Test fun cancellationDuringNativeOpenClosesLateHandleWithoutDecoding() = runBlocking {
        val fixture = Fixture()
        val opening = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        fixture.opening = {
            opening.complete(Unit)
            assertTrue(finish.await(5, TimeUnit.SECONDS))
        }
        val session = voiceCaptureSession(fixture, {}, fixture) { _, _, _ -> floatArrayOf(1f) }
        val job = launch { session.open { it.run(AtomicBoolean()) {} } }
        try {
            withTimeout(5000) { opening.await() }
            job.cancel()
        } finally {
            finish.countDown()
        }
        job.join()
        assertEquals(1, fixture.closes)
        assertEquals(0, fixture.decodes)
        assertTrue(fixture.held.isEmpty())
    }
}

package com.zaroslikov.assistant.llm

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

/** Проверяет владение/отмену в Kotlin на управляемых вызовах, без реального native inference. */
class JniLifecycleTest {
    @Test fun choiceDoesNotPublishPartialLetterOnTruncation() = runBlocking {
        var firstToken = true
        val calls = object : NativeCalls by ControlledCalls() {
            override fun next(handle: Long): ByteArray {
                if (!firstToken) throw IllegalStateException("LIMIT: output truncated")
                firstToken = false
                return "A".toByteArray()
            }
        }
        val engine = JniLlmEngine(calls)
        engine.load(File("unused"))
        try {
            val events = mutableListOf<LlmEvent>()
            val failure = runCatching { engine.choose("текст", "AB").collect { events.add(it) } }.exceptionOrNull()
            assertEquals("LIMIT", (failure as? LlmException)?.code)
            assertTrue(events.isEmpty())
        } finally {
            engine.unload()
        }
    }

    @Test fun choiceIsRestrictedToOfferedLettersAndRequiresEndOfGeneration() = runBlocking {
        var response = "B"
        var remaining = false
        val calls = object : NativeCalls by ControlledCalls() {
            override fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int): Int {
                assertEquals(2, choices)
                assertEquals(5, maxTokens)
                assertFalse(json)
                assertEquals("текст", user.decodeToString())
                remaining = true
                return 1
            }
            override fun next(handle: Long): ByteArray? {
                if (!remaining) return null
                remaining = false
                return response.toByteArray()
            }
        }
        val engine = JniLlmEngine(calls)
        engine.load(File("unused"))
        try {
            for (invalid in listOf("", "A", "BA", "AA", "AC", "АБ")) {
                assertTrue(runCatching { engine.choose("текст", invalid) }.exceptionOrNull() is IllegalArgumentException)
            }
            for (invalid in listOf("", "C", "Б", "A B", "B\n")) {
                response = invalid
                val failure = runCatching { engine.choose("текст", "AB").collect() }.exceptionOrNull()
                assertEquals("CHOICE", (failure as? LlmException)?.code)
            }
            response = "B"
            val event = engine.choose("текст", "AB").single()
            assertEquals("B", (event as LlmEvent.Complete).result.text)
        } finally {
            engine.unload()
        }
    }

    @Test fun generationCannotStartBetweenUnloadCancelAndLock() = runBlocking {
        val dispatcher = PausingDispatcher()
        val calls = ControlledCalls()
        val engine = JniLlmEngine(calls, dispatcher)
        engine.load(File("unused"))
        dispatcher.pauseNext.set(true)
        val unloading = launch(start = CoroutineStart.UNDISPATCHED) { engine.unload() }
        try {
            assertNotNull(dispatcher.pending.get())
            val failure = runCatching { engine.generate("Привет").first() }.exceptionOrNull()
            assertTrue("A scheduled unload must reject new generation", failure is LlmException && failure.code == "BUSY")
        } finally {
            dispatcher.resume()
            withTimeout(3000) { unloading.join() }
            engine.unload()
        }
    }

    @Test fun cancelReleasesOwnerWithBlockedCollector() = runBlocking {
        assertBlockedCollectorCanUnload(explicitCancel = true)
    }

    @Test fun unloadCancelsProducerWithBlockedCollector() = runBlocking {
        assertBlockedCollectorCanUnload(explicitCancel = false)
    }

    private suspend fun assertBlockedCollectorCanUnload(explicitCancel: Boolean) = kotlinx.coroutines.coroutineScope {
        val calls = ControlledCalls()
        val engine = JniLlmEngine(calls)
        engine.load(File("unused"))
        val received = CompletableDeferred<Unit>()
        val collection = launch {
            engine.generate("Привет").collect {
                received.complete(Unit)
                awaitCancellation()
            }
        }
        try {
            withTimeout(3000) { received.await() }
            // Следующий токен уже готов, а collector остаётся приостановленным.
            assertTrue(calls.secondToken.awaitOnIo())
            if (explicitCancel) engine.cancel()
            val unloaded = async { engine.unload() }
            val completed = withTimeoutOrNull(1000) { unloaded.await(); true } ?: false
            assertTrue("unload must not wait for the blocked collector", completed)
            assertEquals(1, calls.closed.get())
        } finally {
            collection.cancelAndJoin()
            engine.unload()
        }
    }

    @Test fun coroutineCancellationAbortsNativePrefill() = runBlocking {
        val calls = ControlledCalls(blockBegin = true)
        val engine = JniLlmEngine(calls)
        engine.load(File("unused"))
        val collection = launch(Dispatchers.Default) { engine.generate("Привет").collect() }
        try {
            assertTrue(calls.began.awaitOnIo())
            collection.cancel()
            assertTrue("Job cancellation must signal native abort during prefill", calls.cancelled.awaitOnIo(1000))
        } finally {
            calls.releaseBegin.countDown()
            withTimeout(3000) { collection.join() }
            engine.unload()
        }
    }

    @Test fun cancelledLoadRollsBackReturnedNativeHandle() = runBlocking {
        val calls = ControlledCalls(blockOpen = true)
        val engine = JniLlmEngine(calls)
        val loading = launch(Dispatchers.Default) { engine.load(File("unused")) }
        try {
            assertTrue(calls.opened.awaitOnIo())
            loading.cancel()
            calls.releaseOpen.countDown()
            withTimeout(3000) { loading.join() }
            assertEquals("A cancelled load must close its newly opened model", 1, calls.closed.get())
            engine.load(File("unused"))
            Unit
        } finally {
            calls.releaseOpen.countDown()
            loading.cancelAndJoin()
            engine.unload()
        }
    }

    private suspend fun CountDownLatch.awaitOnIo(timeoutMs: Long = 3000): Boolean =
        withContext(Dispatchers.IO) { await(timeoutMs, TimeUnit.MILLISECONDS) }

    private class PausingDispatcher : CoroutineDispatcher() {
        val pauseNext = AtomicBoolean()
        val pending = AtomicReference<Runnable?>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (pauseNext.compareAndSet(true, false)) pending.set(block)
            else Dispatchers.IO.dispatch(context, block)
        }
        fun resume() { pending.getAndSet(null)?.run() }
    }

    private class ControlledCalls(
        private val blockBegin: Boolean = false,
        private val blockOpen: Boolean = false,
    ) : NativeCalls {
        val opened = CountDownLatch(1)
        val releaseOpen = CountDownLatch(if (blockOpen) 1 else 0)
        val began = CountDownLatch(1)
        val releaseBegin = CountDownLatch(if (blockBegin) 1 else 0)
        val cancelled = CountDownLatch(1)
        val secondToken = CountDownLatch(1)
        val closed = AtomicInteger()
        private val token = AtomicInteger()
        private val handles = AtomicInteger()
        override fun open(path: ByteArray, context: Int, threads: Int): Long {
            opened.countDown()
            check(releaseOpen.await(5, TimeUnit.SECONDS)) { "Test open was not released" }
            return handles.incrementAndGet().toLong()
        }
        override fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int): Int {
            began.countDown()
            check(releaseBegin.await(5, TimeUnit.SECONDS)) { "Test prefill was not released" }
            return 1
        }
        override fun next(handle: Long): ByteArray {
            if (token.incrementAndGet() >= 2) secondToken.countDown()
            return "Я".toByteArray(Charsets.UTF_8)
        }
        override fun cancel(handle: Long) { cancelled.countDown(); releaseBegin.countDown() }
        override fun reset(handle: Long) { token.set(0) }
        override fun close(handle: Long) { closed.incrementAndGet() }
    }
}

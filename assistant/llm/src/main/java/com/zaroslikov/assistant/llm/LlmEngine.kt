package com.zaroslikov.assistant.llm

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** ttftNanos и lastTokenNanos — смещения от начала запроса до выдачи первого/последнего токена. */
data class LlmResult(val text: String, val promptTokens: Int, val outputTokens: Int,
    val ttftNanos: Long, val totalNanos: Long, val lastTokenNanos: Long = 0)
sealed interface LlmEvent {
    data class Chunk(val text: String) : LlmEvent
    data class Complete(val result: LlmResult) : LlmEvent
}
class LlmException(val code: String, cause: Throwable) : Exception(cause.message, cause)
interface LlmEngine {
    suspend fun load(file: File, context: Int = 2048, threads: Int = 2): Long
    fun generate(text: String, maxTokens: Int = 384, json: Boolean = false): Flow<LlmEvent>
    fun cancel()
    suspend fun unload()
}
internal object NativeBridge {
    init { System.loadLibrary("ferma_llm") }
    external fun open(path: ByteArray, context: Int, threads: Int): Long
    external fun promptTokens(handle: Long, user: ByteArray): IntArray
    external fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int = 0): Int
    external fun next(handle: Long): ByteArray?
    external fun cancel(handle: Long)
    external fun reset(handle: Long)
    external fun close(handle: Long)
}

internal interface NativeCalls {
    fun open(path: ByteArray, context: Int, threads: Int): Long
    fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int = 0): Int
    fun next(handle: Long): ByteArray?
    fun cancel(handle: Long)
    fun reset(handle: Long)
    fun close(handle: Long)
}

internal object JniNativeCalls : NativeCalls {
    override fun open(path: ByteArray, context: Int, threads: Int) = NativeBridge.open(path, context, threads)
    override fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int) =
        NativeBridge.begin(handle, user, maxTokens, json, choices)
    override fun next(handle: Long) = NativeBridge.next(handle)
    override fun cancel(handle: Long) = NativeBridge.cancel(handle)
    override fun reset(handle: Long) = NativeBridge.reset(handle)
    override fun close(handle: Long) = NativeBridge.close(handle)
}

/** Pull-based JNI produces at most one token per collection step, without an output queue. */
class JniLlmEngine internal constructor(
    private val bridge: NativeCalls,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LlmEngine {
    constructor() : this(JniNativeCalls)
    private val owner = Mutex()
    private val cancelLock = Any()
    @Volatile private var handle = 0L
    private var generation: Job? = null
    private var unloadRequests = 0
    private fun <T> native(block: () -> T): T = try { block() } catch (e: IllegalStateException) {
        throw LlmException(e.message?.substringBefore(':') ?: "NATIVE", e)
    }
    override suspend fun load(file: File, context: Int, threads: Int): Long = owner.withLock {
        check(handle == 0L) { "Unload the current model first" }
        var openedHandle = 0L
        try {
            withContext(ioDispatcher) {
                val start = System.nanoTime()
                openedHandle = native { bridge.open(file.canonicalPath.toByteArray(Charsets.UTF_8), context, threads) }
                handle = openedHandle
                currentCoroutineContext().ensureActive()
                System.nanoTime() - start
            }
        } catch (cancelled: CancellationException) {
            // Отмена при возврате из withContext может скрыть уже открытый handle от вызывающего кода.
            try {
                withContext(NonCancellable + ioDispatcher) {
                    synchronized(cancelLock) {
                        if (openedHandle != 0L && handle == openedHandle) {
                            native { bridge.close(openedHandle) }
                            handle = 0L
                        }
                    }
                }
            } catch (cleanup: Throwable) { cancelled.addSuppressed(cleanup) }
            throw cancelled
        }
    }
    override fun generate(text: String, maxTokens: Int, json: Boolean): Flow<LlmEvent> =
        runTurn(text, maxTokens, json, 0)

    /** Только Complete с проверенной буквой после конца генерации. Шаблон применяет только JNI. */
    fun choose(text: String, letters: String): Flow<LlmEvent> {
        require(letters.length in 2..26 && "ABCDEFGHIJKLMNOPQRSTUVWXYZ".startsWith(letters))
        return runTurn(text, 5, false, letters.length)
    }

    private fun runTurn(text: String, maxTokens: Int, json: Boolean, choices: Int): Flow<LlmEvent> = flow { coroutineScope {
        if (!owner.tryLock()) throw LlmException("BUSY", IllegalStateException("Engine busy"))
        val turn = currentCoroutineContext().job
        var watcher: Job? = null
        var failure: Throwable? = null
        try {
            check(handle != 0L) { "Load a model first" }
            synchronized(cancelLock) {
                if (unloadRequests != 0) throw LlmException("BUSY", IllegalStateException("Engine unloading"))
                native { bridge.reset(handle) }
                generation = turn
            }
            // Регистрируем до блокирующего prefill. Обработчик отмены выполняется
            // на отменяющем потоке, в том числе пока producer находится внутри JNI.
            watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                suspendCancellableCoroutine<Nothing> { continuation ->
                    continuation.invokeOnCancellation {
                        synchronized(cancelLock) {
                            if (generation === turn && handle != 0L) native { bridge.cancel(handle) }
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            val start = System.nanoTime()
            val prompt = native { bridge.begin(handle, text.toByteArray(Charsets.UTF_8), maxTokens, json, choices) }
            currentCoroutineContext().ensureActive()
            val bytes = ByteArrayOutputStream()
            var tokens = 0
            var first = 0L
            var last = 0L
            var emitted = ""
            while (true) {
                currentCoroutineContext().ensureActive()
                val piece = native { bridge.next(handle) } ?: break
                last = System.nanoTime() - start
                if (tokens++ == 0) first = last
                require(bytes.size() + piece.size <= 65536) { "Output exceeds 64 KiB" }
                bytes.write(piece)
                if (choices != 0) continue
                // A token may end inside a UTF-8 character. Decode completed prefixes only.
                val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                val input = ByteBuffer.wrap(bytes.toByteArray())
                val chars = java.nio.CharBuffer.allocate(bytes.size())
                val result = decoder.decode(input, chars, false)
                if (result.isError) result.throwException()
                chars.flip()
                val complete = chars.toString()
                if (complete.length > emitted.length) {
                    emit(LlmEvent.Chunk(complete.substring(emitted.length)))
                    emitted = complete
                }
            }
            val full = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
            if (choices != 0 && (full.length != 1 || full[0] !in 'A' until ('A' + choices))) {
                throw LlmException("CHOICE", IllegalStateException("Invalid model choice"))
            }
            emit(LlmEvent.Complete(LlmResult(full, prompt, tokens, first, System.nanoTime() - start, last)))
        } catch (caught: Throwable) {
            val propagated = try {
                currentCoroutineContext().ensureActive()
                caught
            } catch (cancelled: CancellationException) {
                if (cancelled !== caught) cancelled.addSuppressed(caught)
                cancelled
            }
            failure = propagated
            throw propagated
        } finally {
            try {
                synchronized(cancelLock) {
                    generation = null
                    watcher?.cancel()
                    if (handle != 0L) native { bridge.reset(handle) }
                }
            } catch (cleanup: Throwable) {
                if (failure != null) failure.addSuppressed(cleanup) else throw cleanup
            } finally { owner.unlock() }
        }
    } }.flowOn(ioDispatcher).buffer(0)
    override fun cancel() {
        val turn = synchronized(cancelLock) { generation }
        // Отмена producer также освобождает rendezvous-отправку заблокированному collector.
        turn?.cancel(CancellationException("LLM generation cancelled"))
    }
    override suspend fun unload() {
        synchronized(cancelLock) { unloadRequests++ }
        try {
            cancel()
            withContext(ioDispatcher) { owner.withLock {
                synchronized(cancelLock) { if (handle != 0L) { native { bridge.close(handle) }; handle = 0L } }
            } }
        } finally { synchronized(cancelLock) { unloadRequests-- } }
    }
}

class FakeLlmEngine(private val reply: String = "Привет") : LlmEngine {
    private var loaded = false
    private var cancelled = false
    override suspend fun load(file: File, context: Int, threads: Int): Long { loaded = true; return 0 }
    override fun generate(text: String, maxTokens: Int, json: Boolean): Flow<LlmEvent> = flow {
        check(loaded)
        cancelled = false
        if (cancelled) throw LlmException("CANCELLED", IllegalStateException())
        val output = if (json) "{\"answer\":\"Привет\"}" else reply
        emit(LlmEvent.Chunk(output))
        if (cancelled) throw LlmException("CANCELLED", IllegalStateException())
        emit(LlmEvent.Complete(LlmResult(output, 0, 0, 0, 0)))
    }
    override fun cancel() { cancelled = true }
    override suspend fun unload() { loaded = false }
}

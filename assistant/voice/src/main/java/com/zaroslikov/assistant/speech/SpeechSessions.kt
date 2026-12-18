package com.zaroslikov.assistant.speech

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun interface SpeechTurn {
    suspend fun run(stop: AtomicBoolean, publish: suspend (SpeechState) -> Unit): String
}

internal fun interface SpeechSession {
    suspend fun open(use: suspend (SpeechTurn) -> Unit)
}

internal fun Exception.speechErrorKind(): SpeechErrorKind = when (this) {
    is VoiceFailure -> kind
    is SecurityException -> SpeechErrorKind.NO_PERMISSION
    else -> SpeechErrorKind.OTHER
}

/** Команды экрана и публикация результатов выполняются в главном потоке. */
internal class SpeechSessions(
    private val scope: CoroutineScope,
    private val available: () -> Boolean,
    private val session: SpeechSession,
    private val idleMs: Long = 30_000
) : SpeechInput {
    private val main = scope.coroutineContext.minusKey(Job)
    private val current = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val state: StateFlow<SpeechState> = current
    private val lease = Mutex()
    private var worker: Job? = null
    private var waiting: CompletableDeferred<AtomicBoolean?>? = null
    private var stopRequested = AtomicBoolean()

    override fun isAvailable() = available()

    override fun start() {
        if (!scope.isActive || current.value != SpeechState.Idle) return
        if (!isAvailable()) {
            cancel()
            current.value = SpeechState.Error(SpeechErrorKind.UNAVAILABLE)
            return
        }
        val stop = AtomicBoolean()
        stopRequested = stop
        val next = waiting
        if (next != null) {
            waiting = null
            current.value = SpeechState.Preparing
            next.complete(stop)
            return
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            // Отменённый native-вызов должен вернуть управление и освободить пакеты.
            val failure = try {
                lease.withLock {
                    ensureActive()
                    session.open { turn ->
                        withContext(main) { runTurns(turn, stop) }
                    }
                }
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.speechErrorKind()
            }
            if (!isActive || worker !== coroutineContext[Job]) return@launch
            // Ошибка захвата могла уже дойти до экрана и быть сброшена, пока завершался вызов JNI.
            when (current.value) {
                SpeechState.Preparing, is SpeechState.Listening, SpeechState.Recognizing ->
                    current.value = SpeechState.Error(failure)
                else -> Unit
            }
        }
        worker = job
        current.value = SpeechState.Preparing
        job.start()
    }

    private suspend fun runTurns(turn: SpeechTurn, first: AtomicBoolean) {
        val owner = currentCoroutineContext()
        var stop = first
        while (true) {
            owner.ensureActive()
            val text = turn.run(stop) { state ->
                withContext(main) {
                    owner.ensureActive()
                    current.value = state
                }
            }.trim()
            if (text.isEmpty()) throw VoiceFailure(SpeechErrorKind.NO_MATCH)
            stop = awaitStart(text) ?: return
        }
    }

    // Устанавливаем ожидание до публикации: подписчик может сразу вызвать consume и start.
    // Таймер и start забирают ожидание на главном потоке, поэтому старт не теряется на границе таймаута.
    private suspend fun awaitStart(text: String): AtomicBoolean? = coroutineScope {
        ensureActive()
        val next = CompletableDeferred<AtomicBoolean?>()
        waiting = next
        val timer = launch {
            delay(idleMs)
            if (waiting === next) {
                waiting = null
                next.complete(null)
            }
        }
        try {
            current.value = SpeechState.Result(text)
            next.await()
        } finally {
            timer.cancel()
            if (waiting === next) waiting = null
        }
    }

    override fun stop() {
        if (current.value is SpeechState.Listening) stopRequested.set(true)
    }

    override fun cancel() {
        waiting = null
        worker?.cancel()
        current.value = SpeechState.Idle
    }

    override fun consume() {
        when (current.value) {
            is SpeechState.Result, is SpeechState.Error -> current.value = SpeechState.Idle
            else -> Unit
        }
    }

    override fun release() {
        scope.cancel()
        cancel()
    }
}

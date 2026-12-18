package com.zaroslikov.assistant.speech

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SpeechOutput {
    fun isAvailable(): Boolean
    suspend fun isReady(): Boolean

    /** Возвращает управление после последнего отсчёта и освобождения устройства. */
    suspend fun speak(text: String)
    fun cancel()
}

class SpeechOutputInterrupted : Exception()

/** Общий замок для всех экземпляров чата, включая уходящий экран. */
internal val speechDevice = Mutex()

internal class PlaybackSession {
    private val current = AtomicReference<Job?>()

    suspend fun run(block: suspend () -> Unit) = coroutineScope {
        val owner = coroutineContext.job
        // После отмены JNI может ещё завершать работу. Новый ход дождётся освобождения замка.
        val previous = current.get()
        check(previous == null || previous.isCancelled)
        check(current.compareAndSet(previous, owner) || current.compareAndSet(null, owner))
        try {
            speechDevice.withLock {
                currentCoroutineContext().ensureActive()
                block()
            }
        } finally {
            current.compareAndSet(owner, null)
        }
    }

    fun cancel() {
        current.get()?.cancel()
    }
}

internal class PlaybackGuard {
    private var device: Int? = null

    fun check(focusLost: Boolean, call: Boolean, route: Int?) {
        if (focusLost || call || (device != null && device != route)) throw SpeechOutputInterrupted()
        device = route
    }
}

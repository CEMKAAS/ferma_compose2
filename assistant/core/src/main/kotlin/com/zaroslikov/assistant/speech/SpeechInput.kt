package com.zaroslikov.assistant.speech

import kotlinx.coroutines.flow.StateFlow

/** Состояние голосового ввода. */
sealed interface SpeechState {
    data object Idle : SpeechState

    data object Preparing : SpeechState

    /** Микрофон активен. [rms] — относительная громкость от 0 до 1. */
    data class Listening(val rms: Float = 0f) : SpeechState

    /** Микрофон закрыт, локальный движок обрабатывает законченную фразу. */
    data object Recognizing : SpeechState

    /** Распознано; текст уходит в чат, затем состояние снова Idle. */
    data class Result(val text: String) : SpeechState

    data class Error(val kind: SpeechErrorKind) : SpeechState
}

enum class SpeechErrorKind {
    /** Устройство или сборка не поддерживает голосовой ввод. */
    UNAVAILABLE,
    /** Нет разрешения на микрофон. */
    NO_PERMISSION,
    /** Ничего не услышали / не распознали. */
    NO_MATCH,
    ASR_PACK,
    VAD_PACK,
    INTERRUPTED,
    BUSY,
    OTHER
}

/**
 * Порт голосового ввода. В диалог поступает только окончательный текст.
 */
interface SpeechInput {
    val state: StateFlow<SpeechState>

    /** Поддержка микрофона. Пакеты проверяются отдельно при открытии. */
    fun isAvailable(): Boolean

    fun start()
    fun stop()
    fun cancel()

    /** Сбросить [SpeechState.Result]/[SpeechState.Error] в Idle после обработки. */
    fun consume()

    fun release()
}

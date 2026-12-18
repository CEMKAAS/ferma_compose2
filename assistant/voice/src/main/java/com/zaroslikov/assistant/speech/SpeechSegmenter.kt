package com.zaroslikov.assistant.speech

/** Одна реплика PCM mono 16 кГц. По достижении лимита отбрасываем незавершённую команду. */
internal class SpeechSegmenter(private val isSpeech: (FloatArray) -> Boolean) {
    companion object {
        const val FRAME = 512
        private const val PRE_ROLL = 10 // 320 мс
        private const val ONSET = 3 // 96 мс подряд, чтобы не реагировать на щелчок
        private const val END_SILENCE = 22 // 704 мс
        private const val MAX_FRAMES = 20 * 16000 / FRAME
    }

    private val audio = FloatArray(MAX_FRAMES * FRAME)
    private var frames = 0
    private var start = -1
    private var consecutive = 0
    private var silence = 0

    /** При true остановить захват и передать результат finish() распознавателю. */
    fun accept(frame: FloatArray): Boolean {
        require(frame.size == FRAME)
        check(frames < MAX_FRAMES && silence < END_SILENCE)
        frame.copyInto(audio, frames++ * FRAME)
        if (isSpeech(frame)) {
            silence = 0
            if (start < 0 && ++consecutive == ONSET) {
                start = (frames - ONSET - PRE_ROLL).coerceAtLeast(0)
            }
        } else {
            consecutive = 0
            if (start >= 0) silence++
        }
        return frames == MAX_FRAMES || silence == END_SILENCE
    }

    /** Также используется при нажатии «Стоп» до естественной паузы. */
    fun finish(): FloatArray? {
        if (start < 0 || frames == MAX_FRAMES && silence < END_SILENCE) return null
        return audio.copyOfRange(start * FRAME, frames * FRAME)
    }
}

package com.zaroslikov.assistant.speech

import android.os.SystemClock
import com.zaroslikov.assistant.core.PackAccess
import java.util.concurrent.atomic.AtomicBoolean

/** Контрольный прогон без микрофона. Время точки остановки отсчитывается по PCM. */
data class VoiceReplay(val text: String, val openMs: Long, val vadMs: Long, val asrMs: Long, val endpointMs: Int)

suspend fun replayVoice(packs: PackAccess, pcm: FloatArray): VoiceReplay {
    val start = SystemClock.elapsedRealtime()
    return withVoiceModels(packs) { models ->
        val opened = SystemClock.elapsedRealtime()
        val (samples, endpoint) = segmentVoice(pcm, models::isSpeech)
        val detected = SystemClock.elapsedRealtime()
        val text = samples?.let(models::recognize).orEmpty()
        VoiceReplay(
            text, opened - start, detected - opened,
            if (samples == null) 0 else SystemClock.elapsedRealtime() - detected, endpoint
        )
    }
}

/** До передачи первого кадра VAD и до результата. Файл читается без пауз между кадрами. */
data class CaptureReplay(val text: String, val readyMs: Long, val totalMs: Long)

/** Тот же путь подготовки, что у микрофона. Входом служат последовательные контрольные фразы. */
suspend fun replayVoiceTurns(packs: PackAccess, signals: List<FloatArray>): List<CaptureReplay> {
    val results = mutableListOf<CaptureReplay>()
    var started = SystemClock.elapsedRealtime()
    var ready = 0L
    val session = voiceCaptureSession(packs, beforeOpen = {}) { vad, _, _ ->
        ready = SystemClock.elapsedRealtime()
        checkNotNull(segmentVoice(signals[results.size], vad::isSpeech).first)
    }
    session.open { turn ->
        repeat(signals.size) {
            val text = turn.run(AtomicBoolean()) {}
            val finished = SystemClock.elapsedRealtime()
            results += CaptureReplay(text, ready - started, finished - started)
            started = finished
        }
    }
    return results
}

private fun segmentVoice(pcm: FloatArray, isSpeech: (FloatArray) -> Boolean): Pair<FloatArray?, Int> {
    val segment = SpeechSegmenter(isSpeech)
    val frame = FloatArray(SpeechSegmenter.FRAME)
    for (i in 0..pcm.size - frame.size step frame.size) {
        pcm.copyInto(frame, 0, i, i + frame.size)
        if (segment.accept(frame)) return segment.finish() to (i + frame.size) / 16
    }
    return segment.finish() to 0
}

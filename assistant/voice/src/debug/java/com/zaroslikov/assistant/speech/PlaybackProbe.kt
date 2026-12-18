package com.zaroslikov.assistant.speech

import android.content.Context
import android.os.Debug
import android.os.SystemClock
import com.zaroslikov.assistant.core.PackAccess
import kotlin.math.PI
import kotlin.math.sin

/** Контрольный сигнал проходит через тот же AudioTrack и тот же аудиофокус, что и синтез. */
class PlaybackProbe(private val context: Context) {
    private val session = PlaybackSession()

    /** Синтетическая реплика. firstAudioMs — первое продвижение счётчика AudioTrack. */
    data class Measurement(
        val openMs: Long,
        val renderMs: Long,
        val firstAudioMs: Long,
        val elapsedMs: Long,
        val durationMs: Long,
        val samples: FloatArray,
        val usedClip: Boolean,
        val nativeDeltaBytes: Long
    )

    suspend fun measure(
        packs: PackAccess,
        text: String,
        audible: Boolean,
        voice: AssistantVoice = AssistantVoice.DENIS,
        useClips: Boolean = false,
        silentTrack: Boolean = false
    ): Measurement {
        require(!(audible && silentTrack))
        val initialNative = Debug.getNativeHeapAllocatedSize()
        val start = SystemClock.elapsedRealtime()
        var opened = 0L
        var native = 0L
        var ready = 0L
        var first = 0L
        lateinit var audio: SpeechAudio
        suspend fun render(): SpeechAudio {
            audio = synthesize(packs, text, voice, replies = if (useClips) context.assets else null) {
                opened = SystemClock.elapsedRealtime()
                native = Debug.getNativeHeapAllocatedSize()
            }
            ready = SystemClock.elapsedRealtime()
            if (opened == 0L) native = Debug.getNativeHeapAllocatedSize()
            // На телефоне измеряем движение AudioTrack без вывода реплики на динамик.
            if (silentTrack) return SpeechAudio(audio.samples.copyOf(), audio.sampleRate).also { it.samples.fill(0f) }
            return audio
        }
        session.run {
            if (audible || silentTrack) playSpeech(context, { first = SystemClock.elapsedRealtime() }, ::render)
            else render()
        }
        val split = if (opened == 0L) start else opened
        return Measurement(
            split - start, ready - split, if (first != 0L) first - start else 0,
            SystemClock.elapsedRealtime() - start, audio.samples.size * 1000L / audio.sampleRate, audio.samples,
            usedClip = opened == 0L, nativeDeltaBytes = native - initialNative
        )
    }

    suspend fun tone(durationMs: Int, onPlaying: () -> Unit = {}) = session.run {
        require(durationMs in 200..5000)
        playSpeech(context, onPlaying) {
            val rate = 22050
            SpeechAudio(FloatArray(rate * durationMs / 1000) { i ->
                (0.02 * sin(2 * PI * 440 * i / rate)).toFloat()
            }, rate)
        }
    }

    fun cancel() = session.cancel()

    /** Сравнение сегмента VAD с полной синтетической записью в проверке произношения. */
    suspend fun recognizeFull(packs: PackAccess, signals: List<FloatArray>): List<String> =
        withVoiceModels(packs) { models -> signals.map(models::recognize) }
}

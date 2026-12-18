package com.zaroslikov.assistant.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.zaroslikov.assistant.core.PackAccess
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock

class AndroidSpeechInput(context: Context, packs: PackAccess) : SpeechInput by SpeechSessions(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    available = { voiceRuntime != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) },
    session = voiceCaptureSession(packs, beforeOpen = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw VoiceFailure(SpeechErrorKind.NO_PERMISSION)
        }
    }) { vad, stop, publish ->
        speechDevice.withLock {
            Microphone(context).capture(vad, stop, publish)
        }
    }
)

/** Живёт ровно один захват. Все обращения к устройству выполняются в IO. */
private class Microphone(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
        ?: throw VoiceFailure(SpeechErrorKind.UNAVAILABLE)
    private val interrupted = AtomicBoolean()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { change ->
            if (change < 0) interrupted.set(true)
        }
        .build()

    private val guard = CaptureGuard()

    private fun checkAccess(record: AudioRecord? = null) {
        guard.check(
            permitted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            focusLost = interrupted.get(),
            call = manager.mode != AudioManager.MODE_NORMAL,
            muted = manager.isMicrophoneMute ||
                (Build.VERSION.SDK_INT >= 29 && record?.activeRecordingConfiguration?.isClientSilenced == true),
            route = record?.routedDevice?.id
        )
    }

    @SuppressLint("MissingPermission") // checkAccess проверяет разрешение до открытия и во время чтения.
    suspend fun capture(
        vad: VoiceRuntime.Vad,
        stop: AtomicBoolean,
        publish: suspend (SpeechState) -> Unit
    ): FloatArray {
        currentCoroutineContext().ensureActive()
        checkAccess()
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw VoiceFailure(SpeechErrorKind.BUSY)
        }
        try {
            val channel = AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.ENCODING_PCM_16BIT
            val minBytes = AudioRecord.getMinBufferSize(RATE, channel, format)
            if (minBytes <= 0) throw VoiceFailure(SpeechErrorKind.UNAVAILABLE)
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, channel, format,
                maxOf(minBytes, SpeechSegmenter.FRAME * 2 * 10)
            )
            try {
                currentCoroutineContext().ensureActive()
                checkAccess()
                if (record.state != AudioRecord.STATE_INITIALIZED) throw VoiceFailure(SpeechErrorKind.BUSY)
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw VoiceFailure(SpeechErrorKind.BUSY)
                }
                checkAccess(record)
                publish(SpeechState.Listening())
                return read(record, vad, stop, publish)
            } finally {
                try {
                    if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
                } finally {
                    record.release()
                }
            }
        } finally {
            manager.abandonAudioFocusRequest(focus)
        }
    }

    private suspend fun read(
        record: AudioRecord,
        vad: VoiceRuntime.Vad,
        stop: AtomicBoolean,
        publish: suspend (SpeechState) -> Unit
    ): FloatArray {
        val segment = SpeechSegmenter(vad::isSpeech)
        val pcm = ShortArray(SpeechSegmenter.FRAME)
        val frame = FloatArray(pcm.size)
        val started = SystemClock.elapsedRealtime()
        var filled = 0
        var nextCheck = started
        while (true) {
            currentCoroutineContext().ensureActive()
            val now = SystemClock.elapsedRealtime()
            if (now >= nextCheck) {
                checkAccess(record)
                nextCheck = now + 32
            }
            if (stop.get()) break
            if (now - started >= 20_000) throw VoiceFailure(SpeechErrorKind.NO_MATCH)
            // Не зависаем внутри read при потере устройства, отмене или уходе в фон.
            val count = record.read(pcm, filled, pcm.size - filled, AudioRecord.READ_NON_BLOCKING)
            if (count < 0) throw VoiceFailure(SpeechErrorKind.BUSY)
            filled += count
            if (filled < pcm.size) {
                delay(8)
                continue
            }
            filled = 0
            var power = 0f
            for (i in frame.indices) {
                frame[i] = pcm[i] / 32768f
                power += frame[i] * frame[i]
            }
            if (segment.accept(frame)) break
            publish(SpeechState.Listening(rms = (sqrt(power / frame.size) * 8f).coerceAtMost(1f)))
        }
        checkAccess(record)
        return segment.finish() ?: throw VoiceFailure(SpeechErrorKind.NO_MATCH)
    }

    private companion object {
        const val RATE = 16000
    }
}

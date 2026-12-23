package com.zaroslikov.assistant.speech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackKind
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class AndroidSpeechOutput(private val context: Context, private val packs: PackAccess) : SpeechOutput {
    private val session = PlaybackSession()
    private val settings = VoiceSettings(context)

    override fun isAvailable() = voiceRuntime != null

    override suspend fun isReady() = withContext(Dispatchers.IO) {
        try {
            isAvailable() && packs.withPack(settings.selected.packId, PackKind.TTS) { true }
        } catch (_: IOException) {
            false
        }
    }

    override suspend fun speak(text: String) {
        check(isAvailable())
        require(text.isNotBlank())
        session.run {
            playSpeech(context) { synthesize(packs, text, settings.selected, replies = context.assets) }
        }
    }

    override fun cancel() = session.cancel()
}

internal suspend fun playSpeech(
    context: Context,
    onPlaying: () -> Unit = {},
    render: suspend () -> SpeechAudio
) = withContext(Dispatchers.IO) {
    val manager = checkNotNull(context.getSystemService(AudioManager::class.java))
    val interrupted = AtomicBoolean()
    val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { if (it < 0) interrupted.set(true) }
        .build()
    val guard = PlaybackGuard()
    fun checkAccess(track: AudioTrack? = null) {
        guard.check(interrupted.get(), manager.mode != AudioManager.MODE_NORMAL, track?.routedDevice?.id)
    }

    // Не выводим на динамик ответ, подготовленный до отключения наушников.
    val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) interrupted.set(true)
        }
    }
    val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(noisy, filter)
    try {
        checkAccess()
        val audio = render()
        currentCoroutineContext().ensureActive()
        checkAccess()
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw SpeechOutputInterrupted()
        }
        try {
            audio.play(attributes, onPlaying, ::checkAccess)
        } finally {
            manager.abandonAudioFocusRequest(focus)
        }
    } finally {
        context.unregisterReceiver(noisy)
    }
}

private suspend fun SpeechAudio.play(
    attributes: AudioAttributes,
    onPlaying: () -> Unit,
    checkAccess: (AudioTrack) -> Unit
) {
    require(samples.isNotEmpty())
    val channel = AudioFormat.CHANNEL_OUT_MONO
    val encoding = AudioFormat.ENCODING_PCM_FLOAT
    val minBytes = AudioTrack.getMinBufferSize(sampleRate, channel, encoding)
    check(minBytes > 0)
    val track = AudioTrack.Builder()
        .setAudioAttributes(attributes)
        .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate)
            .setEncoding(encoding).setChannelMask(channel).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(minBytes)
        .build()
    try {
        check(track.state == AudioTrack.STATE_INITIALIZED)
        currentCoroutineContext().ensureActive()
        checkAccess(track)
        track.play()
        // Короткой фразы может не хватить для старта потока на некоторых устройствах.
        val pcm = if (samples.size < track.bufferSizeInFrames) samples.copyOf(track.bufferSizeInFrames) else samples
        val deadline = SystemClock.elapsedRealtime() + pcm.size * 1000L / sampleRate + 5000
        var sent = 0
        var started = false
        while (true) {
            currentCoroutineContext().ensureActive()
            checkAccess(track)
            check(track.playState == AudioTrack.PLAYSTATE_PLAYING && SystemClock.elapsedRealtime() < deadline)
            if (sent < pcm.size) {
                val count = track.write(pcm, sent, pcm.size - sent, AudioTrack.WRITE_NON_BLOCKING)
                check(count >= 0)
                sent += count
            }
            // write сообщает лишь о приёме в очередь. Микрофон ждёт окончания вывода.
            val head = track.playbackHeadPosition
            if (!started && head > 0) {
                started = true
                onPlaying()
            }
            if (head >= pcm.size) break
            delay(8)
        }
    } finally {
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
        } finally {
            track.release()
        }
    }
}

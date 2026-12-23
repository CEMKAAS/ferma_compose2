package com.zaroslikov.assistant.speech

import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PlaybackTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun audioTrackDrainsCancelsAndHandlesFocusLoss() = runBlocking {
        compose.setContent { androidx.compose.material3.Text("Проверка воспроизведения") }
        compose.waitForIdle()
        val probe = PlaybackProbe(context)
        val start = SystemClock.elapsedRealtime()
        probe.tone(600)
        assertTrue(SystemClock.elapsedRealtime() - start >= 500)

        val started = CompletableDeferred<Unit>()
        val playing = async(Dispatchers.Main) { probe.tone(5000) { started.complete(Unit) } }
        withTimeout(5000) { started.await() }
        probe.cancel()
        withTimeout(2000) { playing.join() }
        assertTrue(playing.isCancelled)

        val restarted = CompletableDeferred<Unit>()
        val result = async(Dispatchers.Main) {
            try {
                probe.tone(5000) { restarted.complete(Unit) }
                false
            } catch (_: SpeechOutputInterrupted) {
                true
            }
        }
        withTimeout(5000) { restarted.await() }
        val manager = checkNotNull(context.getSystemService(AudioManager::class.java))
        val other = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener { }.build()
        try {
            assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, manager.requestAudioFocus(other))
            assertTrue(withTimeout(3000) { result.await() })
        } finally {
            manager.abandonAudioFocusRequest(other)
        }
        probe.tone(200)
    }
}

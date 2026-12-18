package com.zaroslikov.assistant.speech

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.ui.chat.SpokenReply
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReplyLatencyTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = context.noBackupFilesDir.resolve("reply-latency-" + UUID.randomUUID())
    private val packs = PackModule.access(AndroidPackManager(context, root))
    private val probe = PlaybackProbe(context)

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun everyReplyHasBothVoicesAndNewTextFallsBackToPiper() = runBlocking {
        for (voice in AssistantVoice.entries) {
            for (reply in SpokenReply.entries) {
                val sound = probe.measure(packs, reply.text, false, voice, useClips = true)
                assertTrue("$voice $reply", sound.usedClip)
                assertTrue(sound.samples.any { abs(it) > 0.01f })
            }
            val newText = "Назовите сумму."
            assertTrue(SpokenReply.entries.none { it.text == newText })
            assertFalse(probe.measure(packs, newText, false, voice, useClips = true).usedClip)
        }
    }

    @Test fun compareDirectAndPreparedSpeechOnSilentTrack() = runBlocking {
        // Как и в чате, запрашиваем аудиофокус при видимом экране.
        compose.setContent { androidx.compose.material3.Text("Проверка задержки озвучивания") }
        compose.waitForIdle()
        for (voice in AssistantVoice.entries) {
            val start = SystemClock.elapsedRealtime()
            packs.withPack(voice.packId, PackKind.TTS) { }
            Log.i("ReplyLatency", "voice=$voice installMs=${SystemClock.elapsedRealtime() - start}")
            val cases = listOf(SpokenReply.PREVIEW, SpokenReply.COUNT, SpokenReply.SAVED)
            for ((index, reply) in cases.withIndex()) {
                // Чередуем порядок измерений, чтобы один путь не оказывался всегда первым.
                for (prepared in listOf(index % 2 == 0, index % 2 != 0)) {
                    val result = probe.measure(packs, reply.text, false, voice, useClips = prepared, silentTrack = true)
                    with(result) {
                        assertEquals(prepared, usedClip)
                        assertTrue(firstAudioMs in (openMs + renderMs)..elapsedMs && firstAudioMs > 0)
                        assertTrue(elapsedMs - firstAudioMs >= durationMs - 250)
                        Log.i("ReplyLatency", "voice=$voice reply=$reply clip=$usedClip openMs=$openMs " +
                            "renderMs=$renderMs firstAudioMs=$firstAudioMs durationMs=$durationMs " +
                            "nativeDeltaBytes=$nativeDeltaBytes")
                    }
                }
            }
        }
    }
}

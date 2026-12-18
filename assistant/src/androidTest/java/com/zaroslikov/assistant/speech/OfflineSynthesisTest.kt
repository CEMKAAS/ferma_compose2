package com.zaroslikov.assistant.speech

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackError
import com.zaroslikov.assistant.data.packs.PackException
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.data.packs.PackSource
import com.zaroslikov.assistant.ui.chat.SpokenReply
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class OfflineSynthesisTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = context.noBackupFilesDir.resolve("tts-test-" + UUID.randomUUID())
    private val packs = AndroidPackManager(context, root)
    private val output = AndroidSpeechOutput(context, packs)

    private val settings = VoiceSettings(context)
    private val previous = settings.selected
    private val probe = PlaybackProbe(context)
    private val audible = setOf(SpokenReply.PREVIEW, SpokenReply.COUNT, SpokenReply.SAVED)

    @After fun cleanup() {
        settings.selected = previous
        root.deleteRecursively()
    }

    @Before fun prepare() {
        compose.setContent { androidx.compose.material3.Text("Проверка синтеза") }
        compose.waitForIdle()
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        settings.selected = AssistantVoice.DENIS
    }

    @Test fun irinaRendersEveryReplyOfflineAndCanSwitchWithoutRestart() = runBlocking {
        val access = PackModule.access(packs)
        val speaker = AndroidSpeechOutput(context, access)
        settings.selected = AssistantVoice.IRINA
        assertTrue(speaker.isReady())
        assertEquals(PackStatus.MISSING, packs.status(VoiceProfile.TTS_ID, PackKind.TTS))
        val recordings = render(access, AssistantVoice.IRINA, "IrinaTtsTest")
        verifyAudio(access, recordings, "IrinaTtsTest")
        settings.selected = AssistantVoice.DENIS
        speaker.speak(SpokenReply.COUNT.text)
        assertEquals(PackStatus.READY, packs.status(VoiceProfile.TTS_ID, PackKind.TTS))
    }

    @Test fun allRepliesRenderOfflineAndInputSurvivesCorruptOutput() = runBlocking {
        assertFalse(output.isReady())
        packs.install(PackSource.Bundled("ru-tts-1.fmpack"))
        assertTrue(output.isReady())
        assertEquals(PackStatus.MISSING, packs.status(VoiceProfile.ASR_ID, PackKind.ASR))
        packs.withPack(VoiceProfile.TTS_ID, PackKind.TTS) {
            assertFalse(output.isReady())
            try {
                packs.remove(VoiceProfile.TTS_ID)
                fail("Занятый пакет удалён")
            } catch (e: PackException) {
                assertEquals(PackError.BUSY, e.reason)
            }
        }
        val recordings = render(packs, AssistantVoice.DENIS, "OfflineTtsTest")

        packs.install(PackSource.Bundled("ru-asr-1.fmpack"))
        packs.install(PackSource.Bundled("silero-vad-1.fmpack"))
        root.resolve("ru-tts/v1/files/ru.txt").writeText("изменено")
        assertFalse(output.isReady())
        try {
            output.speak(SpokenReply.COUNT.text)
            fail("Изменённый словарь попал в синтез")
        } catch (e: PackException) {
            assertEquals(PackError.CORRUPT, e.reason)
        }
        assertEquals(PackStatus.CORRUPT, packs.status(VoiceProfile.TTS_ID, PackKind.TTS))
        verifyAudio(packs, recordings, "OfflineTtsTest")
        packs.remove(VoiceProfile.TTS_ID)
        assertFalse(output.isReady())
        assertEquals(PackStatus.READY, packs.status(VoiceProfile.ASR_ID, PackKind.ASR))
        assertEquals(PackStatus.READY, packs.status(VoiceProfile.VAD_ID, PackKind.VAD))
    }

    private suspend fun render(access: PackAccess, voice: AssistantVoice, tag: String): Map<SpokenReply, FloatArray> {
        val recordings = mutableMapOf<SpokenReply, FloatArray>()
        for (reply in SpokenReply.entries) {
            val result = probe.measure(access, reply.text, reply in audible, voice)
            with(result) {
                Log.i(tag, "reply=${reply.name} openMs=$openMs renderMs=$renderMs " +
                    "firstAudioMs=$firstAudioMs elapsedMs=$elapsedMs durationMs=$durationMs")
                assertTrue(durationMs in 200..20000)
                if (reply in audible) {
                    assertTrue(firstAudioMs in (openMs + renderMs)..elapsedMs)
                    assertTrue(elapsedMs - firstAudioMs >= durationMs - 250)
                }
                val pcm = FloatArray((samples.size * 16000L / 22050).toInt() + 24000)
                for (i in 0 until pcm.size - 24000) {
                    val position = i * 22050.0 / 16000
                    val index = position.toInt()
                    val next = samples[(index + 1).coerceAtMost(samples.lastIndex)]
                    pcm[i + 8000] = samples[index] + (next - samples[index]) * (position - index).toFloat()
                }
                recordings[reply] = pcm
            }
        }

        return recordings
    }

    private suspend fun verifyAudio(access: PackAccess, recordings: Map<SpokenReply, FloatArray>, tag: String) {
        // Повторное распознавание только синтетического сигнала. Аудио пользователя не записывается.
        val full = recordings.keys.zip(probe.recognizeFull(access, recordings.values.toList())).toMap()
        for ((reply, text) in full) Log.i(tag, "full=${reply.name} text=$text")
        for (reply in audible) {
            val decoded = replayVoice(access, recordings.getValue(reply))
            Log.i(tag, "loopback=${reply.name} endpointMs=${decoded.endpointMs} text=${decoded.text}")
            assertTrue(decoded.endpointMs > 0 && decoded.text.isNotBlank())
        }
        assertTrue(full.getValue(SpokenReply.PREVIEW).contains("кнопку", ignoreCase = true))
        assertTrue(full.getValue(SpokenReply.SAVED).contains("сохранены", ignoreCase = true))
    }
}

package com.zaroslikov.assistant.speech

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.data.packs.PackSource
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class OfflineVoiceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = context.noBackupFilesDir.resolve("offline-voice-" + UUID.randomUUID())
    private val packs = AndroidPackManager(context, root)

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun consecutiveTurnsRecognizeSpeechAndReleaseBundledPacks() = runBlocking {
        val access = PackModule.access(packs)
        val pcm = sample()
        val signals = listOf(pcm, pcm)
        // Первая сессия включает установку, вторая начинается с уже проверенных при установке файлов.
        repeat(2) { session ->
            val turns = replayVoiceTurns(access, signals)
            assertEquals(signals.size, turns.size)
            turns.forEachIndexed { index, turn ->
                Log.i("VoiceStartup", "session=$session turn=$index readyMs=${turn.readyMs} totalMs=${turn.totalMs}")
                val text = turn.text.lowercase()
                assertTrue(text, "каждый новый" in text && "углубления" in text)
            }
            assertEquals(PackStatus.READY, packs.status(VoiceProfile.ASR_ID, PackKind.ASR))
            assertEquals(PackStatus.READY, packs.status(VoiceProfile.VAD_ID, PackKind.VAD))
        }
    }

    @Test fun signedModelsRecognizeRussianAndRejectNoise() = runBlocking {
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission(android.Manifest.permission.INTERNET))
        packs.install(PackSource.Bundled("ru-asr-1.fmpack"))
        packs.install(PackSource.Bundled("silero-vad-1.fmpack"))
        assertEquals(PackStatus.MISSING, packs.status(VoiceProfile.TTS_ID, PackKind.TTS))
        assertEquals(PackStatus.MISSING, packs.status("llm", PackKind.LLM))
        val pcm = sample()
        val random = Random(10)
        val noise = FloatArray(pcm.size) { (random.nextFloat() - 0.5f) * 0.02f }
        val noisy = FloatArray(pcm.size) { (pcm[it] + noise[it]).coerceIn(-1f, 1f) }
        for ((name, audio) in listOf("silence" to FloatArray(pcm.size), "noise" to noise,
            "clean" to pcm, "noisy" to noisy)) {
            val start = SystemClock.elapsedRealtime()
            val result = replayVoice(packs, audio)
            Log.i("OfflineVoiceTest", "case=$name openMs=${result.openMs} vadMs=${result.vadMs} " +
                "asrMs=${result.asrMs} endpointMs=${result.endpointMs} totalMs=${SystemClock.elapsedRealtime() - start}")
            if (audio === pcm || audio === noisy) {
                val text = result.text.lowercase()
                assertTrue(text, "каждый новый" in text && "углубления" in text)
                assertTrue(result.endpointMs in 1..audio.size / 16)
            } else {
                assertEquals("", result.text)
                assertEquals(0L, result.asrMs)
                assertEquals(0, result.endpointMs)
            }
        }
        packs.remove("ru-asr")
        packs.remove("silero-vad")
    }

    /** Фиксированный PCM16 mono 16 кГц с паузами по краям для проверки окончания фразы. */
    private fun sample(): FloatArray {
        val wav = context.assets.open("voice/ru.wav").use { it.readBytes() }
        val buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000, buffer.getInt(24))
        assertEquals(1, buffer.getShort(22).toInt())
        assertEquals(16, buffer.getShort(34).toInt())
        val length = buffer.getInt(40) / 2
        val samples = FloatArray(length + 24000)
        for (i in 0 until length) samples[i + 8000] = buffer.getShort(44 + 2 * i) / 32768f
        return samples
    }
}

package com.zaroslikov.assistant.speech

import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.data.packs.PackSource
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MicrophoneTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val root = context.noBackupFilesDir.resolve("mic-" + UUID.randomUUID())
    private val packs = AndroidPackManager(context, root)

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun missingPackagesPrecedePermissionAndNoServiceIsStarted() = runBlocking {
        val noMicPermission = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
        }
        val speech = AndroidSpeechInput(noMicPermission, packs)
        try {
            suspend fun expectError(kind: SpeechErrorKind) {
                instrumentation.runOnMainSync(speech::start)
                val result = withTimeout(15_000) { speech.state.first { it != SpeechState.Preparing } }
                assertEquals(SpeechState.Error(kind), result)
                instrumentation.runOnMainSync(speech::consume)
            }
            expectError(SpeechErrorKind.ASR_PACK)
            packs.install(PackSource.Bundled("ru-asr-1.fmpack"))
            expectError(SpeechErrorKind.VAD_PACK)
            packs.install(PackSource.Bundled("silero-vad-1.fmpack"))
            expectError(SpeechErrorKind.NO_PERMISSION)
            packs.withPack(VoiceProfile.ASR_ID, PackKind.ASR) { expectError(SpeechErrorKind.BUSY) }
        } finally {
            instrumentation.runOnMainSync(speech::release)
        }
    }

    /** Запускать с разрешением RECORD_AUDIO только в тестовом APK на эмуляторе. */
    @Test fun realAudioRecordReleasesBothModelsOnCancelAndPermissionLoss() = runBlocking {
        assertEquals(PackageManager.PERMISSION_GRANTED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        compose.setContent { androidx.compose.material3.Text("Проверка микрофона") }
        compose.waitForIdle()
        val permission = object : ContextWrapper(context) {
            @Volatile var denied = false
            override fun checkSelfPermission(permission: String): Int =
                if (permission == Manifest.permission.RECORD_AUDIO && denied) PackageManager.PERMISSION_DENIED
                else super.checkSelfPermission(permission)
        }
        val speech = AndroidSpeechInput(permission, PackModule.access(packs))
        try {
            suspend fun start() {
                instrumentation.runOnMainSync(speech::start)
                val state = withTimeout(30_000) { speech.state.first { it != SpeechState.Preparing } }
                assertTrue(state.toString(), state is SpeechState.Listening)
                assertEquals(PackStatus.BUSY, packs.status(VoiceProfile.ASR_ID, PackKind.ASR))
                assertEquals(PackStatus.BUSY, packs.status(VoiceProfile.VAD_ID, PackKind.VAD))
            }
            start()
            instrumentation.runOnMainSync(speech::cancel)
            assertEquals(SpeechState.Idle, speech.state.value)
            start()
            val audio = requireNotNull(context.getSystemService(AudioManager::class.java))
            val other = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setOnAudioFocusChangeListener { }.build()
            try {
                assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(other))
                val lost = withTimeout(5000) { speech.state.first { it !is SpeechState.Listening } }
                assertEquals(SpeechState.Error(SpeechErrorKind.INTERRUPTED), lost)
            } finally {
                audio.abandonAudioFocusRequest(other)
            }
            instrumentation.runOnMainSync(speech::consume)
            start()
            permission.denied = true
            val stopped = withTimeout(5000) { speech.state.first { it !is SpeechState.Listening } }
            assertEquals(SpeechState.Error(SpeechErrorKind.NO_PERMISSION), stopped)
        } finally {
            instrumentation.runOnMainSync(speech::release)
            withTimeout(5000) {
                while (packs.status(VoiceProfile.ASR_ID, PackKind.ASR) == PackStatus.BUSY) delay(25)
            }
        }
        packs.remove(VoiceProfile.ASR_ID)
        packs.remove(VoiceProfile.VAD_ID)
    }
}

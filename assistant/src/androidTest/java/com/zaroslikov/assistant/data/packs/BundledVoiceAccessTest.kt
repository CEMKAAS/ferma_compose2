package com.zaroslikov.assistant.data.packs

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.speech.VoiceProfile
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class BundledVoiceAccessTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = context.noBackupFilesDir.resolve("voice-auto-" + UUID.randomUUID())
    private val manager = AndroidPackManager(context, root)
    private val access = PackModule.access(manager)

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun cleanOfflineStartConcurrentPreparationAndReopen() = runBlocking {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        assertEquals(PackStatus.INCOMPATIBLE, access.status(VoiceProfile.ASR_ID, PackKind.TTS))
        assertEquals(PackStatus.MISSING, access.status("demo-vad", PackKind.VAD))
        assertEquals(PackStatus.MISSING, access.status("llm", PackKind.LLM))
        assertTrue(manager.list().isEmpty())
        assertEquals(PackStatus.MISSING, access.status(VoiceProfile.VAD_ID, PackKind.VAD))
        access.withPack(VoiceProfile.VAD_ID, PackKind.VAD) {
            val results = List(3) { async { access.status(VoiceProfile.VAD_ID, PackKind.VAD) } }.awaitAll()
            assertEquals(List(3) { PackStatus.BUSY }, results)
        }
        assertEquals(PackStatus.READY, access.status(VoiceProfile.VAD_ID, PackKind.VAD))
        val profiles = mapOf(
            VoiceProfile.ASR_ID to PackKind.ASR,
            VoiceProfile.TTS_ID to PackKind.TTS,
            VoiceProfile.FEMALE_TTS_ID to PackKind.TTS,
        )
        for ((id, kind) in profiles) {
            access.withPack(id, kind) {
                assertEquals(1L, it.version)
                assertTrue(it.directory.resolve("license.txt").isFile)
            }
        }
        assertEquals(profiles.keys + VoiceProfile.VAD_ID, manager.list().map { it.packId }.toSet())
        val reopened = PackModule.access(AndroidPackManager(context, root))
        for ((id, kind) in profiles) assertEquals(PackStatus.READY, reopened.status(id, kind))
    }

    @Test fun corruptModelIsRepairedAndConsumerFailureIsNotRetried() = runBlocking {
        val id = VoiceProfile.VAD_ID
        val model = access.withPack(id, PackKind.VAD) { pack ->
            pack.directory.walkTopDown().first { it.isFile && it.name != "license.txt" }
        }
        val size = model.length()
        model.writeText("broken")
        assertEquals(PackStatus.CORRUPT, access.status(id, PackKind.VAD))
        assertEquals(PackStatus.CORRUPT, manager.status(id, PackKind.VAD))
        var calls = 0
        val failure = IOException("consumer")
        try {
            access.withPack(id, PackKind.VAD) {
                calls++
                assertEquals(size, model.length())
                assertEquals(PackStatus.BUSY, access.status(id, PackKind.VAD))
                throw failure
            }
        } catch (e: IOException) {
            assertSame(failure, e)
        }
        assertEquals(1, calls)
        assertEquals(PackStatus.READY, manager.status(id, PackKind.VAD))
    }
}

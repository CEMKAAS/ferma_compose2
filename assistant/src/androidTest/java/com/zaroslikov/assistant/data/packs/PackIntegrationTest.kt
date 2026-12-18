package com.zaroslikov.assistant.data.packs

import android.graphics.Bitmap
import android.content.res.AssetFileDescriptor
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.speech.AssistantVoice
import com.zaroslikov.assistant.speech.VoiceSettings
import com.zaroslikov.assistant.ui.packs.PacksDialog
import com.zaroslikov.assistant.ui.packs.PacksViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.UUID

class PackIntegrationTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = context.noBackupFilesDir.resolve("packs-test-" + UUID.randomUUID())
    private val manager = AndroidPackManager(context, root)
    private val id = "demo-vad"

    @After fun cleanup() { root.deleteRecursively() }

    @Test fun signedVoiceProfilesCannotExchangeKeysKindsOrFiles() {
        val keys = listOf("stage8-demo", "stage10-voice", "stage11-tts", "stage11-irina").associateWith { keyId ->
            val encoded = context.assets.open("assistant-keys/$keyId.der").use { it.readBytes() }
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))
        }
        val container = PackContainer(keys)
        fun header(id: String) = context.assets.open("assistant-packs/$id-1.fmpack").use(container::readHeader)
        val demo = header("demo-vad")
        val asr = header("ru-asr")
        val vad = header("silero-vad")
        val tts = header("ru-tts")
        val irina = header("ru-tts-irina")
        with(AndroidPackRuntime(context)) {
            assertTrue(compatible(demo) && testOnly(demo))
            assertFalse(compatible(demo.copy(keyId = asr.keyId)))
            for (voice in listOf(asr, vad, tts, irina)) {
                assertTrue(compatible(voice) && !testOnly(voice))
                for (other in keys.keys - voice.keyId) assertFalse(compatible(voice.copy(keyId = other)))
                assertFalse(compatible(voice.copy(packId = demo.packId)))
                assertFalse(compatible(voice.copy(kind = if (voice.kind == "TTS") "ASR" else "TTS")))
                assertFalse(compatible(voice.copy(runtime = "other")))
                assertFalse(compatible(voice.copy(format = "other")))
                assertFalse(compatible(voice.copy(licenseFiles = emptyList())))
                voice.files.forEach { original ->
                    val files = voice.files.map { if (it == original) it.copy(sha256 = "0".repeat(64)) else it }
                    assertFalse(compatible(voice.copy(files = files)))
                }
            }
            assertFalse(compatible(asr.copy(files = vad.files)))
            assertFalse(compatible(vad.copy(files = asr.files)))
            assertFalse(compatible(tts.copy(files = irina.files)))
            assertFalse(compatible(irina.copy(files = tts.files)))
        }
    }

    @Test fun realVoicePacksStayIndependentAlongsideDemo() = runBlocking {
        manager.install(PackSource.Bundled("demo-vad-1.fmpack"))
        manager.install(PackSource.Bundled("silero-vad-1.fmpack"))
        assertEquals(PackStatus.MISSING, manager.status("ru-asr", PackKind.ASR))
        manager.install(PackSource.Bundled("ru-asr-1.fmpack"))
        val restarted = AndroidPackManager(context, root)
        assertEquals(PackStatus.TEST_ONLY, restarted.status(id, PackKind.VAD))
        assertEquals(PackStatus.INCOMPATIBLE, restarted.status("ru-asr", PackKind.VAD))
        assertEquals(PackStatus.READY, restarted.status("ru-asr", PackKind.ASR))
        assertEquals(PackStatus.READY, restarted.status("silero-vad", PackKind.VAD))
        restarted.withPack("ru-asr", PackKind.ASR) {
            restarted.withPack("silero-vad", PackKind.VAD) {
                for (name in listOf("ru-asr", "silero-vad")) {
                    try {
                        manager.remove(name)
                        fail("Удалён открытый пакет $name")
                    } catch (e: PackException) {
                        assertEquals(PackError.BUSY, e.reason)
                    }
                }
                manager.remove(id)
            }
        }
        root.resolve("silero-vad/v1/files/license.txt").writeText("изменено")
        assertEquals(PackStatus.CORRUPT, manager.status("silero-vad", PackKind.VAD))
        assertEquals(PackStatus.READY, manager.status("ru-asr", PackKind.ASR))
    }

    @Test fun importKeepsSourceAndTestPackIsNeverAvailableForInference() = runBlocking {
        val source = context.cacheDir.resolve("pack-imports").apply { mkdirs() }
            .resolve(UUID.randomUUID().toString() + ".fmpack")
        try {
            val bytes = context.assets.open("assistant-packs/demo-vad-1.fmpack").use { it.readBytes() }
            source.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".test-packs", source)
            assertEquals(1L, manager.install(PackSource.Local(uri)).version)
            val restarted = AndroidPackManager(context, root)
            assertEquals(PackStatus.TEST_ONLY, restarted.status(id, PackKind.VAD))
            try {
                restarted.withPack(id, PackKind.VAD) { fail("Тестовый пакет передан движку") }
                fail()
            } catch (e: PackException) {
                assertEquals(PackError.INCOMPATIBLE, e.reason)
            }
            restarted.remove(id)
            assertArrayEquals(bytes, source.readBytes())
            assertEquals(PackStatus.MISSING, manager.status(id, PackKind.VAD))
        } finally {
            source.delete()
        }
    }

    @Test fun symlinkIsRejectedEvenWithSameContentAndRollbackLeavesTargetAlone() = runBlocking {
        manager.install(PackSource.Bundled("demo-vad-1.fmpack"))
        manager.install(PackSource.Bundled("demo-vad-2.fmpack"))
        val file = root.resolve("$id/v2/files/model.bin")
        val outside = root.resolve("unrelated.bin")
        file.copyTo(outside)
        Files.delete(file.toPath())
        Files.createSymbolicLink(file.toPath(), outside.toPath())
        assertFalse(manager.list().single().healthy)
        assertEquals(1L, manager.rollback(id).version)
        assertTrue(manager.list().single().healthy)
        assertTrue(outside.isFile)
    }

    @Test fun cancellationReleasesStalledDocumentProviderAndKeepsPreviousVersion() = runBlocking {
        manager.install(PackSource.Bundled("demo-vad-1.fmpack"))
        val bytes = context.assets.open("assistant-packs/demo-vad-2.fmpack").use { it.readBytes() }
        val (read, write) = ParcelFileDescriptor.createPipe()
        ParcelFileDescriptor.AutoCloseOutputStream(write).use { writer ->
            writer.write(bytes, 0, bytes.size - 1)
            val transfer = launch(Dispatchers.IO) {
                manager.installDocument { AssetFileDescriptor(read, 0, AssetFileDescriptor.UNKNOWN_LENGTH) }
            }
            withTimeout(5_000) {
                while (!root.resolve("demo-vad/v2/files/license.txt").exists()) delay(10)
            }
            withTimeout(3_000) { transfer.cancelAndJoin() }
            assertTrue(transfer.isCancelled)
            assertFalse(root.resolve("demo-vad/v2").exists())
            assertEquals(1L, manager.list().single().version)
        }
    }

    @Test fun builtInVoicesAreSelectableImmediatelyAndChoiceSurvivesReopening() {
        val vm = PacksViewModel(manager)
        val settings = VoiceSettings(context)
        val initial = settings.selected
        val open = mutableStateOf(true)
        try {
            settings.selected = AssistantVoice.DENIS
            compose.setContent {
                if (open.value) PacksDialog(onDismiss = { open.value = false }, viewModel = vm)
            }
            fun node(label: Int) = compose.onNodeWithText(context.getString(label))
            node(R.string.assistant_voice_denis).assertIsDisplayed().assertIsSelected()
            node(R.string.assistant_voice_irina).assertIsDisplayed().performClick()
            node(R.string.assistant_voice_irina).assertIsSelected()
            assertEquals(AssistantVoice.IRINA, VoiceSettings(context).selected)
            node(R.string.assistant_pack_close).performClick()
            node(R.string.assistant_voice_irina).assertDoesNotExist()
            compose.runOnIdle { open.value = true }
            node(R.string.assistant_voice_irina).assertIsDisplayed().assertIsSelected()
            compose.onNodeWithText("Установить", substring = true).assertDoesNotExist()
            node(R.string.assistant_delete).assertDoesNotExist()
            assertTrue(vm.state.value.bundled.isEmpty())
            assertTrue(runBlocking { manager.list() }.isEmpty())
            val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            context.cacheDir.resolve("voice-ready.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            settings.selected = initial
        }
    }

    @Test fun offlineInstallUpdateRollbackAndConfirmedRemovalFromDialog() {
        val vm = PacksViewModel(manager)
        compose.setContent { PacksDialog(onDismiss = {}, viewModel = vm) }
        fun waitForVersion(version: Long?) {
            compose.waitUntil(10_000) {
                val state = vm.state.value
                !state.busy && state.bundled.containsAll(listOf("demo-vad-1.fmpack", "demo-vad-2.fmpack")) &&
                    state.installed.singleOrNull()?.version == version
            }
        }
        fun tap(text: String) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed().performClick()
        }
        tap(context.getString(R.string.assistant_extra_packs))
        waitForVersion(null)
        tap(context.getString(R.string.assistant_pack_install, "demo-vad-1.fmpack"))
        waitForVersion(1)
        tap(context.getString(R.string.assistant_pack_install, "demo-vad-2.fmpack"))
        waitForVersion(2)
        val back = context.getString(R.string.assistant_pack_rollback, 1)
        compose.onNodeWithText(back).performScrollTo().assertIsDisplayed()
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        context.cacheDir.resolve("packs-ui.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        tap(back)
        waitForVersion(1)
        val delete = context.getString(R.string.assistant_delete)
        tap(delete)
        compose.onNodeWithText(context.getString(R.string.assistant_pack_delete_title, id)).assertIsDisplayed()
        assertEquals(1L, vm.state.value.installed.single().version)
        compose.onAllNodesWithText(delete).onLast().performClick()
        waitForVersion(null)
        compose.onNodeWithText(context.getString(R.string.assistant_pack_removed)).assertIsDisplayed()
    }
}

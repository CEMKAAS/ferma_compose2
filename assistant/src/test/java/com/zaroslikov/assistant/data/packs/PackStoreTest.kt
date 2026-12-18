package com.zaroslikov.assistant.data.packs

import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class PackStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val root get() = folder.root
    private var free = Long.MAX_VALUE
    private var smoke = true
    private var onSmoke: (Long) -> Unit = {}
    private val runtime = object : PackRuntime {
        override fun testOnly(manifest: PackManifest) = manifest.packId == "demo-vad"

        override fun compatible(manifest: PackManifest) = manifest.run {
            format == "demo" && runtime == "demo" && template == "none" && schema == 1
        }
        override fun smoke(manifest: PackManifest, files: File): Boolean {
            onSmoke(manifest.version)
            return smoke && files.resolve("model.bin").readBytes().first() == 1.toByte()
        }
    }

    private fun store() = PackStore(root, PackContainer(TestPackBuilder.keys), 24, runtime) { free }
    private fun install(version: Long = 1L, id: String = "demo", kind: String = "VAD") =
        store().install(TestPackBuilder.bytes(version, id, kind).inputStream()) {}
    private fun expect(reason: PackError, block: () -> Unit) {
        assertEquals(reason, assertThrows(PackException::class.java, block).reason)
    }

    private fun bundled(
        bytes: ByteArray = TestPackBuilder.bytes(packId = "silero-vad"),
        checkpoint: () -> Unit = {},
    ) = runBlocking {
        store().withBundledPack("silero-vad", PackKind.VAD, { bytes.inputStream() }, checkpoint) { it.version }
    }

    @Test fun autoActivationRejectsOtherProfilesAndLeavesNoPartialInstall() {
        expect(PackError.INCOMPATIBLE) { bundled(TestPackBuilder.bytes(packId = "demo-vad")) }
        expect(PackError.INCOMPATIBLE) { bundled(TestPackBuilder.bytes(1, "silero-vad", "ASR")) }
        expect(PackError.INCOMPATIBLE) { bundled(TestPackBuilder.bytes(2, "silero-vad")) }
        free = 1L
        expect(PackError.NO_SPACE) { bundled() }
        free = Long.MAX_VALUE
        var cancel = false
        onSmoke = { cancel = true }
        assertThrows(CancellationException::class.java) {
            bundled { if (cancel) throw CancellationException() }
        }
        assertTrue(cancel)
        assertTrue(store().list {}.isEmpty())
        assertEquals(1L, bundled())
    }

    @Test fun damagedBundledPointerIsReplacedOnlyAfterSuccessfulValidation() {
        bundled()
        val marker = root.resolve("silero-vad/current")
        val model = root.resolve("silero-vad/v1/files/model.bin")
        val original = model.readBytes()
        marker.writeText("broken")
        smoke = false
        expect(PackError.SMOKE) { bundled() }
        assertEquals("broken", marker.readText())
        assertArrayEquals(original, model.readBytes())
        smoke = true
        assertEquals(1L, bundled())
        assertEquals(PackStatus.READY, store().status("silero-vad", PackKind.VAD) {})
        assertTrue(marker.delete())
        assertEquals(1L, bundled())
        assertTrue(store().list {}.single().healthy)
    }

    @Test fun healthyUpdatesWinThenVerifiedBackupThenBundledCopy() {
        assertEquals(1L, bundled())
        install(2, "silero-vad")
        install(3, "silero-vad")
        val noAsset = byteArrayOf()
        assertEquals(3L, bundled(noAsset))
        root.resolve("silero-vad/v3/files/model.bin").writeText("broken")
        assertEquals(2L, bundled(noAsset))
        root.resolve("silero-vad/v2/files/model.bin").writeText("broken")
        smoke = false
        expect(PackError.SMOKE) { bundled() }
        assertEquals(2L, store().list {}.single().version)
        smoke = true
        assertEquals(1L, bundled())
        assertEquals(PackStatus.READY, store().status("silero-vad", PackKind.VAD) {})
    }

    @Test fun signedUpdateSurvivesReopenAndRollbackRechecksFiles() {
        assertTrue(store().list {}.isEmpty())
        assertNull(install().previousVersion)
        assertEquals(1L, install(2).previousVersion)
        assertEquals(2L, install(3).previousVersion)
        assertEquals(3L, store().list {}.single().version)
        assertFalse(root.resolve("demo/v1").exists())
        smoke = false
        expect(PackError.SMOKE) { store().rollback("demo") {} }
        smoke = true
        assertEquals(3L, store().list {}.single().version)
        assertEquals(2L, store().rollback("demo") {}.version)
        assertNull(store().list {}.single().previousVersion)
        expect(PackError.NOT_FOUND) { store().rollback("demo") {} }
        assertEquals(3L, install(3).version)
    }

    @Test fun cancelledAndFailedUpdatesNeverPublishPartialState() {
        install()
        free = 1L
        expect(PackError.NO_SPACE) { install(2) }
        free = Long.MAX_VALUE
        val wrongModel = TestPackBuilder.bytes(2, data = byteArrayOf(9))
        expect(PackError.SMOKE) { store().install(wrongModel.inputStream()) {} }
        val damaged = TestPackBuilder.bytes(2).apply { this[lastIndex] = 0 }
        expect(PackError.CORRUPT) { store().install(damaged.inputStream()) {} }
        var cancel = false
        onSmoke = { if (it == 2L) cancel = true }
        assertThrows(CancellationException::class.java) {
            store().install(TestPackBuilder.bytes(2).inputStream()) { if (cancel) throw CancellationException() }
        }
        assertTrue(cancel)
        assertFalse(root.resolve("demo/v2").exists())
        assertEquals(1L, store().list {}.single().version)
    }

    @Test fun incompleteFirstInstallIsNeverVisibleAndDoesNotBlockRetry() {
        val bytes = TestPackBuilder.bytes()
        expect(PackError.CORRUPT) { store().install(bytes.inputStream(), bytes.size + 1L) {} }
        expect(PackError.CORRUPT) { store().install(bytes.dropLast(1).toByteArray().inputStream()) {} }
        assertFalse(root.resolve("demo").exists())
        val orphan = root.resolve(".install-demo/v1/files").apply { mkdirs() }
        orphan.resolve("partial").writeText("обрыв")
        assertTrue(store().list {}.isEmpty())
        assertFalse(orphan.exists())
        assertTrue(install().healthy)
    }

    @Test fun failedActivationAndCancelledLeaseLeavePreviousStateUsable() {
        install()
        onSmoke = { if (it == 2L) root.resolve("demo/next").mkdir() }
        assertThrows(IOException::class.java) { install(2) }
        assertEquals(1L, store().list {}.single().version)
        assertThrows(CancellationException::class.java) {
            runBlocking { store().withPack("demo", PackKind.VAD, {}) { throw CancellationException() } }
        }
        store().remove("demo")
        assertTrue(store().list {}.isEmpty())
    }

    @Test fun interruptedStreamAndProcessLeftoversRecoverWithoutTouchingOtherPacks() {
        val vad = install()
        val asr = install(id = "speech", kind = "ASR")
        val bytes = TestPackBuilder.bytes(2)
        val interrupted = object : InputStream() {
            var i = 0
            override fun read(): Int {
                if (i == bytes.size - 2) throw IOException("обрыв")
                return bytes[i++].toInt() and 255
            }
        }
        assertThrows(IOException::class.java) { store().install(interrupted) {} }
        val orphan = root.resolve("demo/v2").apply { mkdirs() }
        orphan.resolve("partial").writeText("обрыв")
        root.resolve("demo/next").writeText("обрыв")
        assertEquals(listOf(vad, asr), store().list {})
        assertFalse(orphan.exists())
        assertFalse(root.resolve("demo/next").exists())
        store().remove("demo")
        assertEquals(listOf(asr), store().list {})
        assertFalse(root.resolve("demo").exists())
    }

    @Test fun incompatibleAndDowngradeAreRejectedBeforeActivation() {
        install(2)
        expect(PackError.VERSION) { install() }
        expect(PackError.VERSION) { install(2) }
        expect(PackError.INCOMPATIBLE) { install(3, kind = "TTS") }
        val changes = listOf<(PackManifest) -> PackManifest>(
            { it.copy(minApp = 25) }, { it.copy(maxApp = 23) }, { it.copy(runtime = "other") },
            { it.copy(format = "future") }, { it.copy(schema = 2) }, { it.copy(template = "other") }
        )
        changes.forEach { change ->
            expect(PackError.INCOMPATIBLE) {
                store().install(TestPackBuilder.bytes(3, transform = change).inputStream()) {}
            }
        }
        assertEquals(2L, store().list {}.single().version)
    }

    @Test fun leaseGuardsUpdatesAndRemovalUntilRuntimeReturns() = runBlocking {
        install()
        install(2)
        store().withPack("demo", PackKind.VAD, {}) { pack ->
            assertEquals(2L, pack.version)
            assertTrue(pack.directory.resolve("model.bin").isFile)
            expect(PackError.BUSY) { install(3) }
            expect(PackError.BUSY) { store().remove("demo") }
            expect(PackError.BUSY) { store().rollback("demo") {} }
            install(id = "other", kind = "ASR")
            assertTrue(store().list {}.any { it.packId == "other" && it.healthy })
        }
        store().remove("demo")
        assertEquals(PackStatus.MISSING, store().status("demo", PackKind.VAD) {})
        assertEquals(PackStatus.READY, store().status("other", PackKind.ASR) {})
        assertEquals(PackStatus.INCOMPATIBLE, store().status("other", PackKind.TTS) {})
    }

    @Test fun smokeRunsOnlyOnActivationButLeasesAlwaysVerifyBytes() = runBlocking {
        val opened = mutableListOf<Long>()
        onSmoke = { opened.add(it) }
        install(id = "ru-asr", kind = "ASR")
        install(2, "ru-asr", "ASR")
        assertTrue(store().list {}.single().healthy)
        assertEquals(PackStatus.READY, store().status("ru-asr", PackKind.ASR) {})
        store().withPack("ru-asr", PackKind.ASR, {}) { assertEquals(2L, it.version) }
        assertEquals(listOf(1L, 2L), opened)
        store().rollback("ru-asr") {}
        assertEquals(listOf(1L, 2L, 1L), opened)
        root.resolve("ru-asr/v1/files/model.bin").writeBytes(byteArrayOf(1, 2, 4))
        val failure = try {
            store().withPack("ru-asr", PackKind.ASR, {}) { fail("Передана изменённая модель") }
            null
        } catch (e: PackException) {
            e.reason
        }
        assertEquals(PackError.CORRUPT, failure)
        assertEquals(listOf(1L, 2L, 1L), opened)
    }

    @Test fun nestedVoiceLeasesProtectBothPacksAndExcludeDemoOfSameKind() = runBlocking {
        install(id = "ru-asr", kind = "ASR")
        install(id = "silero-vad")
        install(id = "demo-vad")
        assertEquals(PackStatus.TEST_ONLY, store().status("demo-vad", PackKind.VAD) {})
        try {
            store().withPack("demo-vad", PackKind.VAD, {}) { fail("Демо передано движку") }
            fail()
        } catch (e: PackException) {
            assertEquals(PackError.INCOMPATIBLE, e.reason)
        }
        store().withPack("ru-asr", PackKind.ASR, {}) {
            store().withPack("silero-vad", PackKind.VAD, {}) {
                expect(PackError.BUSY) { store().remove("ru-asr") }
                expect(PackError.BUSY) { install(2, "silero-vad") }
                store().remove("demo-vad")
            }
            assertEquals(PackStatus.READY, store().status("silero-vad", PackKind.VAD) {})
            assertEquals(PackStatus.BUSY, store().status("ru-asr", PackKind.ASR) {})
        }
        assertEquals(PackStatus.READY, store().status("ru-asr", PackKind.ASR) {})
    }

    @Test fun detectsDamageAndAllowsVerifiedRollback() {
        install()
        install(2)
        root.resolve("demo/v2/files/model.bin").writeText("!!!")
        assertFalse(store().list {}.single().healthy)
        assertEquals(PackStatus.CORRUPT, store().status("demo", PackKind.VAD) {})
        expect(PackError.CORRUPT) { install(3) }
        assertEquals(1L, store().rollback("demo") {}.version)
        root.resolve("demo/v1/header").writeText("повреждено")
        assertFalse(store().list {}.single().healthy)
        store().remove("demo")
    }

    @Test fun lostOrChangedPointerNeverDeletesAWorkingVersion() {
        install()
        install(2)
        val marker = root.resolve("demo/current")
        val original = marker.readBytes()
        marker.writeText("VAD\n3\n23\n1")
        assertFalse(store().list {}.single().healthy)
        assertTrue(root.resolve("demo/v2/header").isFile)
        check(marker.delete())
        assertEquals(PackStatus.CORRUPT, store().status("demo", PackKind.VAD) {})
        assertTrue(root.resolve("demo/v1/header").isFile)
        assertTrue(root.resolve("demo/v2/header").isFile)
        marker.writeBytes(original)
        assertEquals(2L, store().list {}.single().version)
    }

    @Test fun arbitraryPathsCannotAddressStorage() {
        install()
        listOf("", "..", "../demo", "x/y", "demo\\", ".locks", "C:").forEach { id ->
            expect(PackError.INVALID) { store().remove(id) }
            expect(PackError.INVALID) { store().rollback(id) {} }
        }
        assertTrue(store().list {}.single().healthy)
    }
}

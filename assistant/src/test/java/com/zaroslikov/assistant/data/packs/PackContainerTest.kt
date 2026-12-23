package com.zaroslikov.assistant.data.packs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException

class PackContainerTest {
    @get:Rule val temporary = TemporaryFolder()
    private val reader = PackContainer(TestPackBuilder.keys)

    private fun rejected(reason: PackError, action: () -> Unit) {
        assertEquals(reason, assertThrows(PackException::class.java) { action() }.reason)
    }

    private fun invalid(transform: (PackManifest) -> PackManifest) {
        rejected(PackError.INVALID) { reader.readHeader(TestPackBuilder.bytes(transform = transform).inputStream()) }
    }

    @Test fun exactHeaderAndMultiChunkPayloadWithShortReads() {
        val data = ByteArray(150000) { it.toByte() }
        val bytes = TestPackBuilder.bytes(data = data) {
            it.copy(files = listOf(it.files.first().copy(path = "ru/model.bin"), it.files.last()))
        }
        val source = object : ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 17))
        }
        val manifest = reader.readHeader(source)
        assertEquals(bytes.size.toLong(), manifest.downloadBytes)
        assertEquals(manifest.installedBytes, source.available().toLong())
        val folder = temporary.newFolder()
        reader.extract(source, manifest, folder) {}
        assertArrayEquals(data, folder.resolve("ru/model.bin").readBytes())
        reader.verify(folder, manifest) {}
    }

    @Test fun unknownKeyAndTamperedSignatureCannotAuthenticate() {
        val bytes = TestPackBuilder.bytes()
        rejected(PackError.UNTRUSTED) { PackContainer(emptyMap()).readHeader(bytes.inputStream()) }
        val offset = 12 + ByteBuffer.wrap(bytes).getInt(8)
        bytes[offset] = bytes[offset].inc()
        rejected(PackError.UNTRUSTED) { reader.readHeader(bytes.inputStream()) }
    }

    @Test fun invalidFramingAndTruncatedHeader() {
        val bytes = TestPackBuilder.bytes()
        for (length in listOf(0, -1, 65537, Int.MAX_VALUE)) {
            val bad = ByteBuffer.wrap(bytes.clone()).putInt(8, length).array()
            rejected(PackError.INVALID) { reader.readHeader(bad.inputStream()) }
        }
        rejected(PackError.CORRUPT) { reader.readHeader(bytes.copyOf(20).inputStream()) }
        bytes[0] = 0
        rejected(PackError.INVALID) { reader.readHeader(bytes.inputStream()) }
    }

    @Test fun nonCanonicalAndInconsistentSignedJson() {
        val bytes = TestPackBuilder.bytes()
        val header = bytes.copyOfRange(12, 12 + ByteBuffer.wrap(bytes).getInt(8)).decodeToString()
        for (changed in listOf(
            header.replaceFirst("{", "{\"schema\":1,"),
            header.replaceFirst("{", "{ "),
            header.replace("\"downloadBytes\":${bytes.size}", "\"downloadBytes\":${bytes.size + 1}"),
        )) {
            rejected(PackError.INVALID) { reader.readHeader(TestPackBuilder.signed(changed.toByteArray()).inputStream()) }
        }
    }

    @Test fun signedPathsCannotEscapeOrCollide() {
        for (path in listOf(
            "../escape.bin", "a/../model.bin", "/root.bin", "d:/file.bin", "a\\b.bin",
            "x//file.bin", "a/./b.bin", "a./model.bin", "a\u0000.bin", "evil.sh", "lib.so",
            "license.txt", "LICENSE.txt", "license.txt/model.bin", "a/".repeat(8) + "b.bin",
        )) {
            invalid { it.copy(files = listOf(it.files.first().copy(path = path), it.files.last())) }
        }
    }

    @Test fun malformedMetadataSizesAndLicenseReferences() {
        invalid { it.copy(packId = "../x") }
        invalid { it.copy(kind = "DATA") }
        invalid { it.copy(version = 0) }
        invalid { it.copy(minApp = 2, maxApp = 1) }
        invalid { it.copy(installedBytes = it.installedBytes + 1) }
        invalid { it.copy(files = emptyList()) }
        invalid { it.copy(licenseFiles = emptyList()) }
        invalid { it.copy(licenseFiles = listOf("missing.txt")) }
        invalid { it.copy(licenseFiles = listOf("model.bin")) }
        invalid { it.copy(files = listOf(it.files.first().copy(sha256 = "bad"), it.files.last())) }
        for (size in listOf(-1L, 0L, Long.MAX_VALUE)) {
            invalid { it.copy(files = listOf(it.files.first().copy(bytes = size), it.files.last())) }
        }
    }

    @Test fun truncatedExtraOrModifiedPayload() {
        val bytes = TestPackBuilder.bytes()
        for (bad in listOf(bytes.copyOf(bytes.size - 1), bytes + 0.toByte(), bytes.clone().apply { this[lastIndex] = 0 })) {
            val source = bad.inputStream()
            val manifest = reader.readHeader(source)
            rejected(PackError.CORRUPT) { reader.extract(source, manifest, temporary.newFolder()) {} }
        }
    }

    @Test fun unexpectedMissingOrDamagedInstalledFile() {
        val source = TestPackBuilder.bytes().inputStream()
        val manifest = reader.readHeader(source)
        val folder = temporary.newFolder()
        reader.extract(source, manifest, folder) {}
        val extra = folder.resolve("extra.bin")
        extra.writeText("extra")
        rejected(PackError.CORRUPT) { reader.verify(folder, manifest) {} }
        check(extra.delete())
        val model = folder.resolve("model.bin")
        model.writeBytes(byteArrayOf(3, 2, 1))
        rejected(PackError.CORRUPT) { reader.verify(folder, manifest) {} }
        check(model.delete())
        rejected(PackError.CORRUPT) { reader.verify(folder, manifest) {} }
    }

    @Test fun nonEmptyStagingIsNeverOverwritten() {
        val source = TestPackBuilder.bytes().inputStream()
        val manifest = reader.readHeader(source)
        val folder = temporary.newFolder()
        val existing = folder.resolve("model.bin").apply { writeText("original") }
        rejected(PackError.INVALID) { reader.extract(source, manifest, folder) {} }
        assertEquals("original", existing.readText())
    }

    @Test fun cancellationInterruptsLargeFile() {
        val source = TestPackBuilder.bytes(data = ByteArray(200000)).inputStream()
        val manifest = reader.readHeader(source)
        val folder = temporary.newFolder()
        assertThrows(CancellationException::class.java) {
            reader.extract(source, manifest, folder) {
                if (source.available().toLong() < manifest.installedBytes) throw CancellationException()
            }
        }
        assertEquals(65536L, folder.resolve("model.bin").length())
    }
}

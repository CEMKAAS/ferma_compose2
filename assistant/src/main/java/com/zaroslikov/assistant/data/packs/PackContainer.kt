package com.zaroslikov.assistant.data.packs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey

@Serializable
internal data class PackManifest(
    val packId: String,
    val kind: String,
    val version: Long,
    val format: String,
    val minApp: Long,
    val maxApp: Long,
    val runtime: String,
    val schema: Int,
    val template: String,
    val downloadBytes: Long,
    val installedBytes: Long,
    val licenseFiles: List<String>,
    val files: List<PackFile>,
    val keyId: String,
)

@Serializable
internal data class PackFile(val path: String, val bytes: Long, val sha256: String)

private const val MAX_BYTES = 8L * 1024 * 1024 * 1024
private const val SIGNATURE_SIZE = 384
internal const val HEADER_LIMIT = 65536 + 12 + SIGNATURE_SIZE
internal const val MAX_CONTAINER_BYTES = MAX_BYTES + HEADER_LIMIT
private val magic = "FMPACK01".toByteArray()
private val id = Regex("[a-z][a-z0-9-]{0,62}")
private val token = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
private val segment = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")
private val digest = Regex("[0-9a-f]{64}")
private val extensions = setOf("bin", "gguf", "onnx", "txt", "json", "tokens", "model", "fst", "vocab", "md")

private fun valid(condition: Boolean, reason: PackError = PackError.INVALID) {
    if (!condition) throw PackException(reason)
}

/** После заголовка идут только байты файлов в подписанном порядке, без ссылок, прав или сжатия. */
internal class PackContainer(keys: Map<String, PublicKey>) {
    private val trustedKeys = keys.toMap()

    fun readHeader(input: InputStream): PackManifest {
        val source = DataInputStream(input)
        val bytes: ByteArray
        val signature: ByteArray
        try {
            valid(ByteArray(magic.size).also(source::readFully).contentEquals(magic))
            val length = source.readInt()
            valid(length in 1..65536)
            bytes = ByteArray(length).also(source::readFully)
            signature = ByteArray(SIGNATURE_SIZE).also(source::readFully)
        } catch (_: EOFException) {
            throw PackException(PackError.CORRUPT)
        }
        val manifest = try {
            Json.decodeFromString(PackManifest.serializer(), bytes.decodeToString())
        } catch (_: IllegalArgumentException) {
            throw PackException(PackError.INVALID)
        }
        // Единственное представление JSON исключает дубли ключей и неоднозначное чтение чисел.
        valid(Json.encodeToString(PackManifest.serializer(), manifest).toByteArray().contentEquals(bytes))
        val key = trustedKeys[manifest.keyId] as? RSAPublicKey ?: throw PackException(PackError.UNTRUSTED)
        valid(key.modulus.bitLength() == 3072, PackError.UNTRUSTED)
        val verified = try {
            Signature.getInstance("SHA256withRSA").run {
                initVerify(key)
                update(bytes)
                verify(signature)
            }
        } catch (_: GeneralSecurityException) {
            false
        }
        valid(verified, PackError.UNTRUSTED)
        validate(manifest)
        valid(manifest.downloadBytes == magic.size + 4 + bytes.size + SIGNATURE_SIZE + manifest.installedBytes)
        return manifest
    }

    private fun validate(m: PackManifest) {
        valid(m.packId.matches(id) && m.kind in setOf("LLM", "ASR", "VAD", "TTS"))
        valid(m.version > 0 && m.schema > 0 && m.minApp > 0 && m.maxApp >= m.minApp)
        valid(listOf(m.format, m.runtime, m.template, m.keyId).all { it.matches(token) })
        valid(m.files.size in 2..256 && m.installedBytes in 1..MAX_BYTES)
        valid(m.licenseFiles.size in 1 until m.files.size)
        val licenses = m.licenseFiles.toMutableSet()
        valid(licenses.size == m.licenseFiles.size)
        val paths = m.files.map { it.path.lowercase() }.toSet()
        valid(paths.size == m.files.size)
        for (file in m.files) {
            valid(file.bytes in 1..MAX_BYTES && file.sha256.matches(digest))
            valid(file.path.length in 1..200)
            val parts = file.path.split('/')
            valid(parts.size <= 8 && parts.all { it.matches(segment) && ".." !in it && !it.endsWith('.') })
            val extension = parts.last().substringAfterLast('.', "")
            valid(extension in extensions)
            for (i in 1 until parts.size) {
                valid(parts.take(i).joinToString("/").lowercase() !in paths)
            }
            if (licenses.remove(file.path)) {
                valid(extension in setOf("txt", "md") && file.bytes <= 1024 * 1024)
            }
        }
        valid(licenses.isEmpty() && m.files.sumOf { it.bytes } == m.installedBytes)
    }

    /** Вызывается только для нового каталога внутри закрытого хранилища приложения. */
    fun extract(input: InputStream, manifest: PackManifest, directory: File, checkpoint: () -> Unit) {
        validate(manifest)
        val root = directory.toPath()
        valid(Files.isDirectory(root, NOFOLLOW_LINKS))
        Files.newDirectoryStream(root).use { valid(!it.iterator().hasNext()) }
        val buffer = ByteArray(64 * 1024)
        for (file in manifest.files) {
            checkpoint()
            val path = root.resolve(file.path)
            Files.createDirectories(path.parent)
            FileChannel.open(path, CREATE_NEW, WRITE).use { output ->
                checkBytes(file, input, Channels.newOutputStream(output), buffer, checkpoint)
                output.force(true)
            }
        }
        checkpoint()
        valid(input.read() == -1, PackError.CORRUPT)
    }

    fun verify(directory: File, manifest: PackManifest, checkpoint: () -> Unit) {
        validate(manifest)
        val root = directory.toPath()
        val files = manifest.files.associateBy { root.resolve(it.path) }.toMutableMap()
        val folders = mutableSetOf<Path>()
        for (path in files.keys) {
            var parent = path.parent
            while (parent != root) {
                folders.add(parent)
                parent = parent.parent
            }
        }
        val buffer = ByteArray(64 * 1024)
        fun visit(folder: Path) {
            valid(Files.isDirectory(folder, NOFOLLOW_LINKS), PackError.CORRUPT)
            Files.newDirectoryStream(folder).use { entries ->
                for (path in entries) {
                    checkpoint()
                    if (folders.remove(path)) {
                        visit(path)
                    } else {
                        val file = files.remove(path) ?: throw PackException(PackError.CORRUPT)
                        valid(Files.isRegularFile(path, NOFOLLOW_LINKS), PackError.CORRUPT)
                        Files.newInputStream(path).use { input ->
                            checkBytes(file, input, null, buffer, checkpoint)
                            valid(input.read() == -1, PackError.CORRUPT)
                        }
                    }
                }
            }
        }
        visit(root)
        valid(files.isEmpty(), PackError.CORRUPT)
    }

    private fun checkBytes(
        file: PackFile,
        input: InputStream,
        output: OutputStream?,
        buffer: ByteArray,
        checkpoint: () -> Unit,
    ) {
        val hash = MessageDigest.getInstance("SHA-256")
        var left = file.bytes
        while (left > 0) {
            checkpoint()
            val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            valid(count > 0, PackError.CORRUPT)
            hash.update(buffer, 0, count)
            output?.write(buffer, 0, count)
            left -= count
        }
        val actual = hash.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        valid(actual == file.sha256, PackError.CORRUPT)
    }
}

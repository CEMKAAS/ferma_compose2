package com.zaroslikov.assistant.data.packs

import com.zaroslikov.assistant.core.PackFiles
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

internal interface PackRuntime {
    fun testOnly(manifest: PackManifest): Boolean = true
    fun compatible(manifest: PackManifest): Boolean
    fun smoke(manifest: PackManifest, files: File): Boolean
}

/**
 * Первая установка публикует каталог целиком. Обновление заменяет только current.
 * До этого момента новый каталог виден только установщику под блокировкой.
 */
internal class PackStore(
    private val root: File,
    private val container: PackContainer,
    private val appVersion: Long,
    private val runtime: PackRuntime,
    private val availableBytes: () -> Long = { root.usableSpace },
) {
    private companion object {
        const val RESERVE = 16L * 1024 * 1024
        val idPattern = Regex("[a-z][a-z0-9-]{0,62}")
        val held = ConcurrentHashMap.newKeySet<String>()
    }

    private fun compatible(m: PackManifest) {
        if (appVersion !in m.minApp..m.maxApp || !runtime.compatible(m)) {
            throw PackException(PackError.INCOMPATIBLE)
        }
    }

    fun install(input: InputStream, length: Long? = null, checkpoint: () -> Unit): InstalledPack =
        readInstall(input, length, checkpoint) { m, header, stream ->
            locked(m.packId) { dir ->
                val old = recover(dir)
                if (old != null) {
                    if (old.kind != m.kind) throw PackException(PackError.INCOMPATIBLE)
                    if (m.version <= old.version) throw PackException(PackError.VERSION)
                    // Нельзя вытеснить исправный резерв повреждённой текущей версией.
                    verified(dir, old.kind, old.version, checkpoint)
                }
                activate(dir, old, m, header, stream, checkpoint)
            }
        }

    private fun readInstall(
        input: InputStream,
        length: Long?,
        checkpoint: () -> Unit,
        install: (PackManifest, ByteArray, InputStream) -> InstalledPack,
    ): InstalledPack {
        checkpoint()
        val stream = input.buffered(HEADER_LIMIT + 1)
        stream.mark(HEADER_LIMIT + 1)
        val m = container.readHeader(stream)
        if (length != null && length != m.downloadBytes) throw PackException(PackError.CORRUPT)
        compatible(m)
        stream.reset()
        val header = ByteArray((m.downloadBytes - m.installedBytes).toInt())
        DataInputStream(stream).readFully(header)
        return install(m, header, stream)
    }

    private fun activate(
        dir: File, old: InstalledPack?, m: PackManifest, header: ByteArray,
        stream: InputStream, checkpoint: () -> Unit, repair: Boolean = false,
    ): InstalledPack {
        // Уже сохранённые версии учтены в usableSpace. Контейнер читаем потоком.
        val required = m.installedBytes + header.size + RESERVE
        if (availableBytes() < required) throw PackException(PackError.NO_SPACE)
        checkpoint()
        val target = if (old == null) root.resolve(".install-" + m.packId) else dir
        val stage = target.resolve("v" + m.version)
        val next = InstalledPack(m.packId, m.kind, m.version, m.installedBytes, old?.version, true)
        try {
            Files.createDirectories(stage.toPath())
            stage.resolve("header").outputStream().use { it.write(header); it.fd.sync() }
            val files = stage.resolve("files")
            Files.createDirectory(files.toPath())
            container.extract(stream, m, files, checkpoint)
            checkActivation(m, files, checkpoint)
            publish(target, next, checkpoint)
            if (old == null) {
                checkpoint()
                val trash = root.resolve(".removed-" + m.packId)
                if (repair) Files.move(dir.toPath(), trash.toPath(), ATOMIC_MOVE)
                Files.move(target.toPath(), dir.toPath(), ATOMIC_MOVE)
                if (repair) discardQuietly(trash)
            }
        } catch (failure: Throwable) {
            val full = failure is IOException && failure !is PackException && availableBytes() < RESERVE
            discardQuietly(if (old == null) target else stage)
            discardQuietly(target.resolve("next"))
            if (full) {
                throw PackException(PackError.NO_SPACE)
            }
            throw failure
        }
        old?.previousVersion?.let { discardQuietly(dir.resolve("v$it")) }
        return next
    }

    fun rollback(id: String, checkpoint: () -> Unit): InstalledPack = locked(id) { dir ->
        val current = recover(dir) ?: throw PackException(PackError.NOT_FOUND)
        val version = current.previousVersion ?: throw PackException(PackError.NOT_FOUND)
        rollbackLocked(dir, current, verified(dir, current.kind, version, checkpoint), checkpoint)
    }

    private fun rollbackLocked(
        dir: File, current: InstalledPack, m: PackManifest, checkpoint: () -> Unit,
    ): InstalledPack {
        val version = m.version
        checkActivation(m, dir.resolve("v$version/files"), checkpoint)
        val next = InstalledPack(dir.name, m.kind, version, m.installedBytes, null, true)
        publish(dir, next, checkpoint)
        discardQuietly(dir.resolve("v" + current.version))
        return next
    }

    fun remove(id: String) = locked(id) { dir ->
        if (!dir.exists()) throw PackException(PackError.NOT_FOUND)
        val trash = root.resolve(".removed-$id")
        Files.move(dir.toPath(), trash.toPath(), ATOMIC_MOVE)
        discard(trash)
    }

    fun list(checkpoint: () -> Unit): List<InstalledPack> {
        if (!root.exists()) return emptyList()
        val names = root.list() ?: throw PackException(PackError.IO)
        return names.map { it.removePrefix(".removed-").removePrefix(".install-") }.filter { it.matches(idPattern) }
            .distinct().sorted().mapNotNull { id ->
                checkpoint()
                try {
                    locked(id) { dir ->
                        val current = recover(dir) ?: return@locked null
                        val healthy = try {
                            val m = verified(dir, current.kind, current.version, checkpoint)
                            m.installedBytes == current.installedBytes
                        } catch (_: IOException) {
                            false
                        }
                        current.copy(healthy = healthy)
                    }
                } catch (e: PackException) {
                    when (e.reason) {
                        PackError.BUSY -> try {
                            readMarker(root.resolve(id))?.copy(busy = true)
                        } catch (_: IOException) {
                            null // Удаление могло завершиться между чтением списка и указателя.
                        }
                        PackError.CORRUPT -> InstalledPack(id, "?", 0, 0, null, false)
                        else -> throw e
                    }
                }
            }
    }

    fun status(id: String, kind: PackKind, checkpoint: () -> Unit): PackStatus = try {
        locked(id) { dir ->
            val current = recover(dir) ?: return@locked PackStatus.MISSING
            if (current.kind != kind.name) return@locked PackStatus.INCOMPATIBLE
            val manifest = verified(dir, current.kind, current.version, checkpoint)
            if (runtime.testOnly(manifest)) PackStatus.TEST_ONLY else PackStatus.READY
        }
    } catch (e: PackException) {
        when (e.reason) {
            PackError.BUSY -> PackStatus.BUSY
            PackError.INCOMPATIBLE -> PackStatus.INCOMPATIBLE
            else -> PackStatus.CORRUPT
        }
    } catch (_: IOException) {
        PackStatus.CORRUPT
    }

    // Проверка, возможное восстановление и использование проходят под одной блокировкой.
    suspend fun <T> withBundledPack(
        id: String,
        kind: PackKind,
        open: () -> InputStream,
        checkpoint: () -> Unit,
        use: suspend (PackFiles) -> T,
    ): T = locked(id) { dir ->
        // У встроенного голоса нет ручного удаления в меню. Если указатель утрачен,
        // подготовим чистую копию из APK, не доверяя номерам версий на диске.
        val current = try {
            recover(dir)
        } catch (e: PackException) {
            if (e.reason != PackError.CORRUPT) throw e
            null
        }
        val installed = current?.let {
            if (current.kind != kind.name) throw PackException(PackError.INCOMPATIBLE)
            if (verifiedVoice(dir, kind, current.version, checkpoint) != null) {
                current
            } else {
                current.previousVersion?.let { verifiedVoice(dir, kind, it, checkpoint) }
                    ?.let { rollbackLocked(dir, current, it, checkpoint) }
            }
        } ?: open().use { input ->
            readInstall(input, null, checkpoint) { m, header, stream ->
                if (m.packId != id || m.kind != kind.name || m.version != 1L || runtime.testOnly(m)) {
                    throw PackException(PackError.INCOMPATIBLE)
                }
                activate(dir, null, m, header, stream, checkpoint, repair = dir.exists())
            }
        }
        checkpoint()
        use(PackFiles(installed.version, dir.resolve("v" + installed.version).resolve("files")))
    }

    private fun verifiedVoice(
        dir: File, kind: PackKind, version: Long, checkpoint: () -> Unit,
    ): PackManifest? = try {
        verified(dir, kind.name, version, checkpoint).also {
            if (runtime.testOnly(it)) throw PackException(PackError.INCOMPATIBLE)
        }
    } catch (e: PackException) {
        when (e.reason) {
            PackError.CORRUPT, PackError.INVALID, PackError.UNTRUSTED -> null
            else -> throw e
        }
    }

    suspend fun <T> withPack(
        id: String,
        kind: PackKind,
        checkpoint: () -> Unit,
        use: suspend (PackFiles) -> T
    ): T = locked(id) { dir ->
        val current = recover(dir) ?: throw PackException(PackError.NOT_FOUND)
        if (current.kind != kind.name) throw PackException(PackError.INCOMPATIBLE)
        val manifest = verified(dir, current.kind, current.version, checkpoint)
        if (runtime.testOnly(manifest)) throw PackException(PackError.INCOMPATIBLE)
        checkpoint()
        use(PackFiles(current.version, dir.resolve("v" + current.version).resolve("files")))
    }

    private fun verified(dir: File, kind: String, version: Long, checkpoint: () -> Unit): PackManifest {
        val base = dir.resolve("v$version")
        val header = base.resolve("header")
        if (!Files.isDirectory(base.toPath(), NOFOLLOW_LINKS) ||
            !Files.isRegularFile(header.toPath(), NOFOLLOW_LINKS) || header.length() > HEADER_LIMIT
        ) throw PackException(PackError.CORRUPT)
        val m = header.inputStream().use { input ->
            container.readHeader(input).also {
                if (input.read() != -1 || it.packId != dir.name || it.kind != kind || it.version != version) {
                    throw PackException(PackError.CORRUPT)
                }
            }
        }
        compatible(m)
        container.verify(base.resolve("files"), m, checkpoint)
        return m
    }

    // Проверяем запуск движка только перед активацией. При каждом чтении проверяются подпись и все файлы.
    private fun checkActivation(manifest: PackManifest, files: File, checkpoint: () -> Unit) {
        checkpoint()
        if (!runtime.smoke(manifest, files)) throw PackException(PackError.SMOKE)
        checkpoint()
    }

    private fun publish(dir: File, pack: InstalledPack, checkpoint: () -> Unit) {
        val next = dir.resolve("next")
        val marker = listOf(pack.kind, pack.version, pack.installedBytes, pack.previousVersion ?: 0)
            .joinToString("\n").toByteArray()
        Files.createFile(next.toPath())
        next.outputStream().use {
            it.write(MessageDigest.getInstance("SHA-256").digest(marker))
            it.write(marker)
            it.fd.sync()
        }
        checkpoint()
        Files.move(next.toPath(), dir.resolve("current").toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
    }

    private fun readMarker(dir: File): InstalledPack? {
        if (!dir.exists()) return null
        val marker = dir.resolve("current")
        if (!Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS) ||
            !Files.isRegularFile(marker.toPath(), NOFOLLOW_LINKS) || marker.length() !in 33..128
        ) throw PackException(PackError.CORRUPT)
        val data = marker.readBytes()
        val body = data.copyOfRange(32, data.size)
        if (!MessageDigest.getInstance("SHA-256").digest(body).contentEquals(data.copyOf(32))) {
            throw PackException(PackError.CORRUPT)
        }
        val lines = body.decodeToString().split('\n')
        val version = lines.getOrNull(1)?.toLongOrNull() ?: 0
        val bytes = lines.getOrNull(2)?.toLongOrNull() ?: 0
        val previous = lines.getOrNull(3)?.toLongOrNull() ?: -1
        if (lines.size != 4 || PackKind.entries.none { it.name == lines[0] } ||
            version <= 0 || bytes <= 0 || previous !in 0 until version
        ) throw PackException(PackError.CORRUPT)
        return InstalledPack(dir.name, lines[0], version, bytes, previous.takeIf { it > 0 }, true)
    }

    private fun recover(dir: File): InstalledPack? {
        val current = readMarker(dir) ?: return null
        val keep = setOf("current", "v" + current.version, "v" + current.previousVersion)
        val entries = dir.listFiles() ?: throw PackException(PackError.IO)
        for (entry in entries) if (entry.name !in keep) discard(entry)
        return current
    }

    // Запрещаем повторный вход в процессе и защищаем файлы от второго процесса на всё время use.
    private inline fun <T> locked(id: String, action: (File) -> T): T {
        if (!id.matches(idPattern)) throw PackException(PackError.INVALID)
        val dir = root.resolve(id)
        val key = dir.absolutePath
        if (!held.add(key)) throw PackException(PackError.BUSY)
        try {
            Files.createDirectories(root.toPath())
            val lockFile = root.resolve(".$id.lock").toPath()
            return FileChannel.open(lockFile, WRITE, CREATE, NOFOLLOW_LINKS).use { channel ->
                val lock = channel.tryLock() ?: throw PackException(PackError.BUSY)
                lock.use {
                    if (Files.isSymbolicLink(dir.toPath())) throw PackException(PackError.CORRUPT)
                    discard(root.resolve(".install-$id"))
                    discard(root.resolve(".removed-$id"))
                    action(dir)
                }
            }
        } finally {
            held.remove(key)
        }
    }

    private fun discard(entry: File) {
        if (Files.isDirectory(entry.toPath(), NOFOLLOW_LINKS)) {
            val children = entry.listFiles() ?: throw PackException(PackError.IO)
            children.forEach(::discard)
        }
        Files.deleteIfExists(entry.toPath())
    }

    private fun discardQuietly(entry: File) {
        try {
            discard(entry)
        } catch (_: IOException) {
            // Следующее открытие повторит уборку по уже опубликованному указателю.
        }
    }
}

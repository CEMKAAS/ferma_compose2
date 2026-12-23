package com.zaroslikov.assistant.core

import java.io.File

enum class PackKind { LLM, ASR, VAD, TTS }
enum class PackStatus { MISSING, INCOMPATIBLE, CORRUPT, BUSY, TEST_ONLY, READY }

data class PackFiles(val version: Long, val directory: File)

/** Доступность файлов не даёт разрешения маршрутизатору использовать движок. */
interface PackAccess {
    suspend fun status(packId: String, kind: PackKind): PackStatus

    /** Завершить все вызовы и закрыть файлы, mmap и native handles до выхода из блока. */
    suspend fun <T> withPack(packId: String, kind: PackKind, use: suspend (PackFiles) -> T): T
}

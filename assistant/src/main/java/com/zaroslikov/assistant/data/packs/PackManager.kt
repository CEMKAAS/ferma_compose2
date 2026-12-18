package com.zaroslikov.assistant.data.packs

import android.net.Uri
import java.io.IOException

interface PackManager {
    suspend fun list(): List<InstalledPack>
    fun bundled(): List<String>
    suspend fun install(source: PackSource): InstalledPack
    suspend fun remove(packId: String)
    suspend fun rollback(packId: String): InstalledPack
}

data class InstalledPack(
    val packId: String,
    val kind: String,
    val version: Long,
    val installedBytes: Long,
    val previousVersion: Long?,
    val healthy: Boolean,
    val busy: Boolean = false
)

sealed interface PackSource {
    data class Bundled(val name: String) : PackSource
    data class Local(val uri: Uri) : PackSource
    data class Download(val url: String) : PackSource
}

enum class PackError {
    INVALID, UNTRUSTED, CORRUPT, INCOMPATIBLE, NO_SPACE, BUSY, IO, SMOKE, VERSION, NOT_FOUND
}

class PackException(val reason: PackError) : IOException(reason.name)

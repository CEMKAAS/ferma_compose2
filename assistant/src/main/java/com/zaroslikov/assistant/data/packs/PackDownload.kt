package com.zaroslikov.assistant.data.packs

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Никаких фоновых проверок обновлений, перенаправлений и запросов с текстом чата. */
internal class PackDownload(
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    suspend fun <T> read(address: String, consume: (InputStream, Long?) -> T): T {
        val uri = try {
            URI(address)
        } catch (_: URISyntaxException) {
            throw PackException(PackError.INVALID)
        }
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrEmpty() ||
            uri.rawUserInfo != null || uri.rawFragment != null || uri.port !in -1..65535 || uri.port == 0
        ) throw PackException(PackError.INVALID)
        val connection = open(uri.toURL())
        try {
            connection.apply {
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept-Encoding", "identity")
            }
            return abortOnCancel(connection::disconnect) {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) throw PackException(PackError.IO)
                val size = connection.contentLengthLong.takeIf { it >= 0 }
                if (size != null && size !in 1..MAX_CONTAINER_BYTES) throw PackException(PackError.INVALID)
                connection.inputStream.use { consume(it, size) }
            }
        } finally {
            connection.disconnect()
        }
    }
}

/** При отмене освобождаем заблокированное чтение с другого потока, не блокируя UI. */
internal suspend fun <T> abortOnCancel(abort: () -> Unit, work: suspend () -> T): T = coroutineScope {
    val owner = coroutineContext
    val watcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!owner.isActive) runCatching(abort)
        }
    }
    try {
        owner.ensureActive()
        work()
    } catch (e: Exception) {
        owner.ensureActive()
        throw e
    } finally {
        watcher.cancel()
    }
}

package com.zaroslikov.assistant.data.packs

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PackDownloadTest {
    private val url = "https://example.invalid/files/demo.fmpack?token=value"
    private val demo = TestPackBuilder.bytes()
    private val end = CountDownLatch(1)
    private var code = 200
    private var length = demo.size.toLong()
    private val fake = object : HttpURLConnection(URL(url)) {
        override fun connect() = Unit
        override fun disconnect() = end.countDown()
        override fun usingProxy() = false
        override fun getResponseCode() = code
        override fun getContentLengthLong() = length
        override fun getInputStream() = ByteArrayInputStream(demo)
    }
    private val download = PackDownload { fake }

    @Test fun unsupportedUrlsRejectedBeforeAnyConnection() {
        for (invalid in listOf(
            "http://example.invalid", "file:///tmp/x", "https:///file", "https://me:password@host/x",
            "https://host/name#fragment", "https://host:99999/", "https://host\\@evil/x", "https://bad host/"
        )) {
            val error = assertThrows(PackException::class.java) {
                runBlocking { PackDownload { error("Запрещено открывать") }.read(invalid) { _, _ -> Unit } }
            }
            assertEquals(PackError.INVALID, error.reason)
        }
    }

    @Test fun explicitRequestDoesNotFollowRedirectsOrCacheInput() = runBlocking {
        download.read(url) { stream, size ->
            assertFalse(fake.instanceFollowRedirects)
            assertFalse(fake.useCaches)
            assertEquals("identity", fake.getRequestProperty("Accept-Encoding"))
            assertTrue(fake.connectTimeout > 0 && fake.readTimeout > 0)
            assertEquals(demo.size.toLong(), size)
            assertArrayEquals(demo, stream.readBytes())
        }
        assertEquals(0L, end.count)
    }

    @Test fun errorsRedirectsAndExcessiveLengthNeverReachInstaller() {
        for (status in listOf(204, 206, 301, 302, 307, 400, 500, 200)) {
            code = status
            if (code == 200) length = Long.MAX_VALUE
            assertThrows(PackException::class.java) {
                runBlocking { download.read(url) { _, _ -> fail() } }
            }
        }
        assertEquals(0L, end.count)
    }

    @Test fun cancellationDisconnectsBlockedTransfer() = runBlocking {
        val started = CountDownLatch(1)
        val transfer = launch(Dispatchers.IO) {
            download.read(url) { _, _ ->
                started.countDown()
                assertTrue(end.await(4, TimeUnit.SECONDS))
            }
        }
        assertTrue(started.await(4, TimeUnit.SECONDS))
        transfer.cancelAndJoin()
        assertTrue(transfer.isCancelled)
        assertEquals(0L, end.count)
    }
}

package com.zaroslikov.assistant.data.packs

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.net.InetSocketAddress
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackHttpsTest {
    @get:Rule val folder = TemporaryFolder()

    // Временный сертификат только для loopback, системное хранилище доверия не меняется.
    private fun tls(): SSLContext {
        val key = folder.root.resolve("loopback.p12")
        val password = UUID.randomUUID().toString()
        val keytool = File(System.getProperty("java.home"), "bin/keytool")
        val process = ProcessBuilder(
            keytool.path, "-genkeypair", "-alias", "loopback", "-keyalg", "RSA", "-storetype", "PKCS12",
            "-keystore", key.path, "-storepass", password, "-validity", "1",
            "-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1"
        ).redirectErrorStream(true).start()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        assertEquals(process.inputStream.bufferedReader().readText(), 0, process.exitValue())
        val keys = KeyStore.getInstance("PKCS12")
        key.inputStream().use { keys.load(it, password.toCharArray()) }
        val server = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        server.init(keys, password.toCharArray())
        val client = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        client.init(keys)
        return SSLContext.getInstance("TLS").apply { init(server.keyManagers, client.trustManagers, null) }
    }

    @Test fun loopbackDownloadActivatesOnlyCompleteSignedContent() {
        val context = tls()
        val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.httpsConfigurator = HttpsConfigurator(context)
        val signed = TestPackBuilder.bytes(data = ByteArray(150000) { 1 })
        val corrupt = TestPackBuilder.bytes(2).apply { this[lastIndex] = 0 }
        server.createContext("/") { exchange ->
            val update = exchange.requestURI.path == "/update"
            val body = if (update) corrupt else signed
            // Второй ответ намеренно передаётся по частям без Content-Length.
            exchange.sendResponseHeaders(200, if (update) 0L else body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        val downloader = PackDownload { url ->
            (url.openConnection() as HttpsURLConnection).apply { sslSocketFactory = context.socketFactory }
        }
        val runtime = object : PackRuntime {
            override fun compatible(manifest: PackManifest) = manifest.runtime == "demo"
            override fun smoke(manifest: PackManifest, files: File) = files.resolve("model.bin").isFile
        }
        val store = PackStore(folder.newFolder(), PackContainer(TestPackBuilder.keys), 24, runtime)
        fun fetch(path: String) = runBlocking {
            downloader.read("https://127.0.0.1:" + server.address.port + path) { input, size ->
                store.install(input, size) {}
            }
        }
        server.start()
        try {
            val installed = fetch("/first")
            assertEquals(1L, installed.version)
            assertEquals(PackError.CORRUPT, assertThrows(PackException::class.java) { fetch("/update") }.reason)
            assertEquals(installed, store.list {}.single())
        } finally {
            server.stop(0)
        }
    }
}

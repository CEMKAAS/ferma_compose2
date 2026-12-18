package com.zaroslikov.assistant.data.packs

import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature

internal object TestPackBuilder {
    private val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
    val keys: Map<String, PublicKey> = mapOf("test" to pair.public)

    fun bytes(
        version: Long = 1L,
        packId: String = "demo",
        kind: String = "VAD",
        data: ByteArray = byteArrayOf(1, 2, 3),
        transform: (PackManifest) -> PackManifest = { it },
    ): ByteArray {
        val license = "Тестовые данные".toByteArray()
        fun file(path: String, payload: ByteArray) = PackFile(
            path, payload.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        )
        val manifest = transform(PackManifest(
            packId, kind, version, "demo", 1, Long.MAX_VALUE, "demo", 1, "none",
            0, data.size.toLong() + license.size, listOf("license.txt"),
            listOf(file("model.bin", data), file("license.txt", license)), "test",
        ))
        var size = 0L
        while (true) {
            val json = Json.encodeToString(PackManifest.serializer(), manifest.copy(downloadBytes = size))
            val bytes = json.toByteArray()
            val total = 8 + 4 + bytes.size + 384 + data.size.toLong() + license.size
            if (size == total) return signed(bytes) + data + license
            size = total
        }
    }

    fun signed(json: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        val output = DataOutputStream(this)
        output.writeBytes("FMPACK01")
        output.writeInt(json.size)
        output.write(json)
        output.write(Signature.getInstance("SHA256withRSA").run {
            initSign(pair.private)
            update(json)
            sign()
        })
    }.toByteArray()
}

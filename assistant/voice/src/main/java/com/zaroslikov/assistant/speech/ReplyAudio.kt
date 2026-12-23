package com.zaroslikov.assistant.speech

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

private const val REPLY_RATE = 22050

/** В APK лежат только короткие реплики, заранее озвученные голосами из этой поставки. */
internal fun readReplyAudio(
    voice: AssistantVoice,
    version: Long,
    text: String,
    open: (String) -> InputStream
): SpeechAudio? {
    if (version != 1L || text.length !in 2..160) return null
    val key = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    return try {
        open("voice/replies/${voice.packId}/$key.pcm").use { input ->
            // AssetInputStream сообщает оставшуюся длину. Дополнительно проверяем конец файла.
            val size = input.available()
            if (size % 2 != 0 || size / 2 !in REPLY_RATE / 5..REPLY_RATE * 20) return null
            val bytes = ByteArray(size)
            DataInputStream(input).readFully(bytes)
            if (input.read() != -1) return null
            val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            SpeechAudio(FloatArray(pcm.remaining()) { pcm.get() / 32768f }, REPLY_RATE)
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

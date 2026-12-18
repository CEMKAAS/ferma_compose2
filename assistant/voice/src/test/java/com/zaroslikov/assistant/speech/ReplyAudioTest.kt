package com.zaroslikov.assistant.speech

import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class ReplyAudioTest {
    private val text = "Изменения сохранены."
    private val digest = "4dd96a79b884be099465f53ddf7d3d8877ea8456563ca1eccf2a59015cdeda03"

    private fun pcm(length: Int) = ByteArray(length).apply {
        this[0] = 0xff.toByte()
        this[1] = 0x7f
        this[2] = 1
        this[3] = 0x80.toByte()
    }

    @Test fun lookupUsesExactTextAndSelectedVoiceForVersionOne() {
        fun path(voice: AssistantVoice, phrase: String): String {
            lateinit var requested: String
            assertNull(readReplyAudio(voice, 1, phrase) {
                requested = it
                throw FileNotFoundException()
            })
            return requested
        }
        assertEquals("voice/replies/ru-tts/$digest.pcm", path(AssistantVoice.DENIS, text))
        assertEquals("voice/replies/ru-tts-irina/$digest.pcm", path(AssistantVoice.IRINA, text))
        assertNotEquals(path(AssistantVoice.DENIS, text), path(AssistantVoice.DENIS, text.lowercase()))
        assertNull(readReplyAudio(AssistantVoice.DENIS, 2, text) { error("чужая версия пакета") })
    }

    @Test fun acceptsBothDurationLimitsAndDecodesSignedLittleEndian() {
        for (size in listOf(4410, 441000)) {
            val audio = checkNotNull(readReplyAudio(AssistantVoice.IRINA, 1, text) {
                pcm(size * 2).inputStream()
            })
            assertEquals(22050, audio.sampleRate)
            assertEquals(size, audio.samples.size)
            assertEquals(1f, audio.samples[0], 0.00005f)
            assertEquals(-1f, audio.samples[1], 0.00005f)
            assertEquals(0f, audio.samples.last(), 0f)
        }
    }

    @Test fun malformedEmptySilentAndOversizedAudioFallBack() {
        for (bytes in listOf(byteArrayOf(), ByteArray(8820), pcm(8818), pcm(8821), pcm(882002))) {
            assertNull(readReplyAudio(AssistantVoice.DENIS, 1, text) { bytes.inputStream() })
        }
    }

    @Test fun mismatchedAssetLengthRejectsBothTruncatedAndTrailingBytes() {
        for (size in listOf(8819, 8821)) {
            val stream = object : ByteArrayInputStream(pcm(size)) {
                override fun available() = 8820
            }
            assertNull(readReplyAudio(AssistantVoice.IRINA, 1, text) { stream })
        }
    }

    @Test fun closesBrokenStreamAndDoesNotSwallowCancellation() {
        var closed = false
        var attempted = false
        val broken = object : InputStream() {
            override fun available() = 8820
            override fun read(): Int {
                attempted = true
                throw IOException()
            }
            override fun close() { closed = true }
        }
        assertNull(readReplyAudio(AssistantVoice.DENIS, 1, text) { broken })
        assertTrue(attempted)
        assertTrue(closed)
        assertThrows(CancellationException::class.java) {
            readReplyAudio(AssistantVoice.DENIS, 1, text) { throw CancellationException() }
        }
    }
}

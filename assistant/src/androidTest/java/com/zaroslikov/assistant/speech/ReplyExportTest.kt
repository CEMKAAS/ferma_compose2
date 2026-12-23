package com.zaroslikov.assistant.speech

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.data.packs.AndroidPackManager
import com.zaroslikov.assistant.data.packs.PackModule
import com.zaroslikov.assistant.ui.chat.SpokenReply
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyExportTest {
    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    @Test fun verifyCatalogAndExportOnRequest() {
        val voices = AssistantVoice.entries
        val replies = SpokenReply.entries
        assertEquals(listOf("ru-tts", "ru-tts-irina"), voices.map { it.packId }.sorted())
        assertEquals(23, replies.size)
        assertTrue(replies.all { it.text.isNotBlank() })
        val keys = replies.associateWith { sha256(it.text.toByteArray(Charsets.UTF_8)) }
        assertEquals(replies.size, keys.values.toSet().size)
        if (InstrumentationRegistry.getArguments().getString("exportReplies") != "true") return

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = context.noBackupFilesDir.resolve("reply-export-" + UUID.randomUUID())
        val packs = PackModule.access(AndroidPackManager(context, root))
        val probe = PlaybackProbe(context)
        val manifest = context.cacheDir.resolve("replies.tsv")
        val rows = mutableListOf("pack\treply\ttext_sha256\tsamples\tpcm_sha256")
        check(!manifest.exists() || manifest.delete())
        try {
            runBlocking {
                for (voice in voices) {
                    val dir = context.cacheDir.resolve("voice-replies/" + voice.packId)
                    check(dir.isDirectory || dir.mkdirs())
                    for ((reply, key) in keys) {
                        val result = probe.measure(packs, reply.text, audible = false, voice = voice)
                        val samples = result.samples
                        assertTrue(samples.size in 4410..441000)
                        assertEquals(0L, result.firstAudioMs)
                        val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (sample in samples) {
                            pcm.putShort((sample.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
                        }
                        val bytes = pcm.array()
                        dir.resolve("$key.pcm").writeBytes(bytes)
                        rows += listOf(voice.packId, reply.name, key, samples.size, sha256(bytes)).joinToString("\t")
                        Log.i("ReplyExport", "${rows.size - 1}/${voices.size * replies.size} $voice $reply")
                    }
                }
            }
            assertEquals(voices.size * replies.size + 1, rows.size)
            manifest.writeText(rows.joinToString("\n", postfix = "\n"))
        } finally {
            root.deleteRecursively()
        }
    }
}

package com.zaroslikov.assistant.speech

import android.content.res.AssetManager
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackKind
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class SpeechAudio(val samples: FloatArray, val sampleRate: Int) {
    init {
        require(sampleRate == 22050 && samples.size in sampleRate / 5..sampleRate * 20)
        require(samples.all { it.isFinite() } && samples.any { abs(it) > 0.01f })
    }
}

/** Полные реплики чата. Пропуск неизвестного слова мог бы изменить смысл ответа. */
internal fun phonemize(text: String, words: Map<String, String>): Array<IntArray> {
    require(text.length in 2..160)
    return text.lowercase().split(Regex("(?<=[.!?]) ")).map { sentence ->
        require(sentence.lastOrNull() in listOf('.', '!', '?'))
        val phones = sentence.dropLast(1).split(' ').joinToString(" ") { token ->
            val word = token.removeSuffix(",")
            requireNotNull(words[word]) + token.substring(word.length)
        } + sentence.last()
        phones.map { it.code }.toIntArray()
    }.toTypedArray()
}

internal fun pronounce(directory: File, text: String): Array<IntArray> {
    val words = directory.resolve("ru.txt").readLines().associate {
        it.substringBefore(' ') to it.substringAfter(' ')
    }
    return phonemize(text, words)
}

/** Готовая реплика привязана к проверенному пакету. Остальной текст синтезируем как обычно. */
internal suspend fun synthesize(
    packs: PackAccess,
    text: String,
    voice: AssistantVoice,
    replies: AssetManager? = null,
    onOpen: () -> Unit = {}
): SpeechAudio = withContext(Dispatchers.IO) {
    val engine = checkNotNull(voiceRuntime)
    packs.withPack(voice.packId, PackKind.TTS) { files ->
        if (replies != null) {
            currentCoroutineContext().ensureActive()
            val audio = readReplyAudio(voice, files.version, text, replies::open)
            currentCoroutineContext().ensureActive()
            if (audio != null) return@withPack audio
        }
        val phones = pronounce(files.directory, text)
        currentCoroutineContext().ensureActive()
        engine.openTts(files.directory, voice).use { model ->
            currentCoroutineContext().ensureActive()
            onOpen()
            model.generate(phones).also { currentCoroutineContext().ensureActive() }
        }
    }
}

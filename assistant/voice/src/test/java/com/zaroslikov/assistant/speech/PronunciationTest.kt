package com.zaroslikov.assistant.speech

import org.junit.Assert.*
import org.junit.Test

class PronunciationTest {
    private val words = mapOf("что" to "ʃtˈo", "это" to "ˈɛtʌ")

    @Test fun preservesQuestionsAndSeparatesSentences() {
        val sentences = phonemize("Что это? Это.", words)
        assertEquals(2, sentences.size)
        assertArrayEquals("ʃtˈo ˈɛtʌ?".map { it.code }.toIntArray(), sentences[0])
        assertArrayEquals("ˈɛtʌ.".map { it.code }.toIntArray(), sentences[1])
    }

    @Test fun missingWordsNumbersOrFragmentsRejectTheWholeAnswer() {
        listOf("", "Это товар.", "Что? Нет.", "Это 10.", "Это", "{что}", "Что?".repeat(50)).forEach {
            assertThrows(IllegalArgumentException::class.java) { phonemize(it, words) }
        }
    }

    @Test fun invalidAudioNeverReachesPlayback() {
        val pcm = FloatArray(22050) { if (it % 2 == 0) 0.1f else -0.1f }
        assertEquals(22050, SpeechAudio(pcm, 22050).sampleRate)
        assertThrows(IllegalArgumentException::class.java) { SpeechAudio(pcm, 16000) }
        assertThrows(IllegalArgumentException::class.java) { SpeechAudio(FloatArray(22050), 22050) }
        assertThrows(IllegalArgumentException::class.java) { SpeechAudio(pcm.apply { this[5] = Float.NaN }, 22050) }
    }
}

package com.zaroslikov.assistant.speech

import org.junit.Assert.*
import org.junit.Test

class SpeechSegmenterTest {
    private val quiet = FloatArray(SpeechSegmenter.FRAME) { .01f }
    private val speech = FloatArray(SpeechSegmenter.FRAME) { .5f }
    private val segment = SpeechSegmenter { it.first() > .1f }

    @Test fun keepsPreRollAndStopsAtFirstLongPause() {
        repeat(30) { assertFalse(segment.accept(quiet)) }
        repeat(8) { assertFalse(segment.accept(speech)) }
        repeat(21) { assertFalse(segment.accept(quiet)) }
        assertTrue(segment.accept(quiet))
        val samples = segment.finish()!!
        assertEquals((10 + 8 + 22) * SpeechSegmenter.FRAME, samples.size)
        assertEquals(.5f, samples[10 * SpeechSegmenter.FRAME], 0f)
        assertEquals(.01f, samples.first(), 0f)
    }

    @Test fun ignoresShortBurstsAndSilenceEvenAtTimeout() {
        repeat(624) { assertFalse(segment.accept(if (it % 3 == 0) quiet else speech)) }
        assertTrue(segment.accept(quiet))
        assertNull(segment.finish())
    }

    @Test fun dropsTruncatedCommandInsteadOfSendingFragment() {
        repeat(624) { assertFalse(segment.accept(speech)) }
        assertTrue(segment.accept(speech))
        assertNull(segment.finish())
    }

    @Test fun shortPauseDoesNotSplitThePhraseAndManualStopFlushesSpeech() {
        repeat(3) { segment.accept(speech) }
        repeat(21) { assertFalse(segment.accept(quiet)) }
        repeat(3) { assertFalse(segment.accept(speech)) }
        repeat(10) { assertFalse(segment.accept(quiet)) }
        assertEquals(37 * SpeechSegmenter.FRAME, segment.finish()!!.size)
    }

    @Test fun manualStopBeforeOnsetProducesNoCommand() {
        repeat(2) { segment.accept(speech) }
        assertNull(segment.finish())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongWindow() {
        segment.accept(FloatArray(511))
    }
}

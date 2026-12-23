package com.zaroslikov.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CaptureGuardTest {
    private val guard = CaptureGuard()

    private fun failure(
        permitted: Boolean = true,
        focusLost: Boolean = false,
        call: Boolean = false,
        muted: Boolean = false,
        route: Int? = null
    ) = assertThrows(VoiceFailure::class.java) {
        guard.check(permitted, focusLost, call, muted, route)
    }.kind

    @Test fun delayedInitialRouteIsAllowedButUnplugOrSwitchInterrupts() {
        guard.check(true, false, false, false, null)
        guard.check(true, false, false, false, 1)
        guard.check(true, false, false, false, 1)
        assertEquals(SpeechErrorKind.INTERRUPTED, failure(route = 2))
        assertEquals(SpeechErrorKind.INTERRUPTED, failure(route = null))
    }

    @Test fun callAndFocusLossInterruptEvenBeforeFirstBuffer() {
        assertEquals(SpeechErrorKind.INTERRUPTED, failure(call = true))
        assertEquals(SpeechErrorKind.INTERRUPTED, failure(focusLost = true))
    }

    @Test fun distinguishesPermissionRevocationFromSilencedInput() {
        guard.check(true, false, false, false, 1)
        assertEquals(SpeechErrorKind.NO_PERMISSION, failure(permitted = false, muted = true, route = 1))
        assertEquals(SpeechErrorKind.BUSY, failure(muted = true, route = 1))
    }
}

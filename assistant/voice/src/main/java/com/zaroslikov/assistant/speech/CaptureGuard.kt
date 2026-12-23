package com.zaroslikov.assistant.speech

/** При смене источника отбрасываем реплику целиком, не склеивая звук разных устройств. */
internal class CaptureGuard {
    private var device: Int? = null

    fun check(permitted: Boolean, focusLost: Boolean, call: Boolean, muted: Boolean, route: Int?) {
        if (!permitted) throw VoiceFailure(SpeechErrorKind.NO_PERMISSION)
        if (focusLost || call || (device != null && device != route)) {
            throw VoiceFailure(SpeechErrorKind.INTERRUPTED)
        }
        if (muted) throw VoiceFailure(SpeechErrorKind.BUSY)
        device = route
    }
}

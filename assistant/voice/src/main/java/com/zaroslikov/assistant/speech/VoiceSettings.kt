package com.zaroslikov.assistant.speech

import android.content.Context

enum class AssistantVoice(val packId: String, internal val modelFile: String, internal val format: String) {
    DENIS(VoiceProfile.TTS_ID, "denis.onnx", "denis-ru-ipa-v1"),
    IRINA(VoiceProfile.FEMALE_TTS_ID, "irina.onnx", "irina-ru-ipa-v1");

    companion object {
        internal fun byId(id: String?) = entries.firstOrNull { it.packId == id }
    }
}

/** Выбор общий для чатов на этом устройстве. Идентификатор не зависит от порядка пунктов меню. */
class VoiceSettings(context: Context) {
    private val preferences = context.getSharedPreferences("assistant_voice", Context.MODE_PRIVATE)

    var selected: AssistantVoice
        get() = AssistantVoice.byId(preferences.getString("voice", null)) ?: AssistantVoice.DENIS
        set(value) {
            preferences.edit().putString("voice", value.packId).apply()
        }
}

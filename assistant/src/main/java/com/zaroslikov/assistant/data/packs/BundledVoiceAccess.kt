package com.zaroslikov.assistant.data.packs

import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackFiles
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import com.zaroslikov.assistant.speech.VoiceProfile

/** Только открытие встроенной модели может распаковать её. Запрос статуса не запускает движок. */
internal class BundledVoiceAccess(private val manager: AndroidPackManager) : PackAccess {
    private val profiles = mapOf(
        VoiceProfile.ASR_ID to PackKind.ASR,
        VoiceProfile.VAD_ID to PackKind.VAD,
        VoiceProfile.TTS_ID to PackKind.TTS,
        VoiceProfile.FEMALE_TTS_ID to PackKind.TTS,
    )

    override suspend fun status(packId: String, kind: PackKind): PackStatus {
        if (packId in profiles && profiles[packId] != kind) return PackStatus.INCOMPATIBLE
        return manager.status(packId, kind)
    }

    override suspend fun <T> withPack(packId: String, kind: PackKind, use: suspend (PackFiles) -> T): T {
        if (packId !in profiles) return manager.withPack(packId, kind, use)
        if (profiles[packId] != kind) throw PackException(PackError.INCOMPATIBLE)
        return manager.withBundledVoice(packId, kind, use)
    }
}

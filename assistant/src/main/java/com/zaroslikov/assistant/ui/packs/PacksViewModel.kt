package com.zaroslikov.assistant.ui.packs

import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.speech.VoiceProfile
import com.zaroslikov.assistant.data.packs.InstalledPack
import com.zaroslikov.assistant.data.packs.PackError
import com.zaroslikov.assistant.data.packs.PackException
import com.zaroslikov.assistant.data.packs.PackManager
import com.zaroslikov.assistant.data.packs.PackSource
import com.zaroslikov.assistant.ui.base.AssistantBaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

internal data class PacksState(
    val installed: List<InstalledPack> = emptyList(),
    val bundled: List<String> = emptyList(),
    val busy: Boolean = false,
    val canCancel: Boolean = false,
    @StringRes val message: Int? = null
) {
    // Встроенными моделями управляет приложение, в том числе при обновлении старой версии.
    val additionalPacks get() = installed.filterNot { it.packId in builtInIds }
    val demos get() = bundled.filter { it.startsWith("demo-") }

    private companion object {
        val builtInIds = setOf(
            VoiceProfile.ASR_ID, VoiceProfile.VAD_ID, VoiceProfile.TTS_ID, VoiceProfile.FEMALE_TTS_ID
        )
    }
}

internal sealed interface PacksIntent {
    data object Refresh : PacksIntent
    data class Install(val source: PackSource) : PacksIntent
    data class Rollback(val id: String) : PacksIntent
    data class Remove(val id: String) : PacksIntent
    data object Cancel : PacksIntent
}

@HiltViewModel
internal class PacksViewModel @Inject constructor(
    private val manager: PackManager
) : AssistantBaseViewModel<PacksState, PacksIntent>(PacksState(), { state, intent ->
    when (intent) {
        PacksIntent.Cancel -> state.copy(canCancel = false)
        else -> state.copy(busy = true, canCancel = intent is PacksIntent.Install, message = null)
    }
}) {
    private var installation: Job? = null

    override fun onIntent(intent: PacksIntent) {
        if (intent == PacksIntent.Cancel) {
            if (getState().canCancel) {
                sendIntent(intent)
                installation?.cancel()
            }
            return
        }
        if (getState().busy) return
        sendIntent(intent)
        viewModelScope.launch {
            val result = try {
                when (intent) {
                    is PacksIntent.Install -> {
                        if (!getState().canCancel) throw CancellationException()
                        // Отмена установки не должна прерывать повторное чтение с диска.
                        supervisorScope {
                            val task = async { manager.install(intent.source) }
                            installation = task
                            task.await()
                        }
                        R.string.assistant_pack_installed
                    }
                    is PacksIntent.Remove -> {
                        manager.remove(intent.id)
                        R.string.assistant_pack_removed
                    }
                    is PacksIntent.Rollback -> {
                        manager.rollback(intent.id)
                        R.string.assistant_pack_restored
                    }
                    PacksIntent.Refresh, PacksIntent.Cancel -> null
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                R.string.assistant_pack_cancelled
            } catch (e: Exception) {
                e.messageId()
            } finally {
                installation = null
                updateState { it.copy(canCancel = false) }
            }
            try {
                val installed = manager.list()
                val bundled = withContext(Dispatchers.IO) { manager.bundled() }
                updateState { PacksState(installed, bundled, message = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateState { PacksState(message = e.messageId()) }
            }
        }
    }
}

@StringRes
private fun Exception.messageId() = when ((this as? PackException)?.reason) {
    PackError.INVALID -> R.string.assistant_pack_invalid
    PackError.UNTRUSTED -> R.string.assistant_pack_untrusted
    PackError.CORRUPT -> R.string.assistant_pack_corrupt
    PackError.INCOMPATIBLE -> R.string.assistant_pack_incompatible
    PackError.NO_SPACE -> R.string.assistant_pack_space
    PackError.BUSY -> R.string.assistant_pack_in_use
    PackError.SMOKE -> R.string.assistant_pack_smoke
    PackError.VERSION -> R.string.assistant_pack_version
    PackError.NOT_FOUND -> R.string.assistant_pack_missing
    PackError.IO, null -> R.string.assistant_pack_io
}

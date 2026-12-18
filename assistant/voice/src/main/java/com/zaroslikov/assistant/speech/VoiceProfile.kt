package com.zaroslikov.assistant.speech

import android.content.res.AssetManager
import android.util.Log
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.core.PackStatus
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Допуск только проверенных графов, словаря и лицензий до передачи данных в JNI. */
object VoiceProfile {
    const val ASR_ID = "ru-asr"
    const val VAD_ID = "silero-vad"
    const val TTS_ID = "ru-tts"
    const val FEMALE_TTS_ID = "ru-tts-irina"

    private val dictionary = mapOf(
        "tokens.txt" to "e8a50ae0c75612d18cfcf3f90800dca79f961e3ed97f9574f3535194469187fd",
        "ru.txt" to "8fbbf809ed774e5a9be95319bf23ae1766d0a9051bc8a0190a9ec95eed785a12"
    )
    private val tts = mapOf(
        AssistantVoice.DENIS to dictionary + mapOf(
            "denis.onnx" to "4834628dc805fb73b0456c4b42a9ffbd6c9c05f64d868ef5627f9911a8b7069f",
            "license.txt" to "8a96753819b7623d146213806969f6980fd5fbd54b621db5ebb8b05cad78c47f"
        ),
        AssistantVoice.IRINA to dictionary + mapOf(
            "irina.onnx" to "b78671347262e79a3a2770ecc309a700692e408234b6e0073f0f2ad210265073",
            "license.txt" to "dc2f69db5665a4718dd603f86338e34b05375fb0947f85998950755c9487e4e5"
        )
    )

    private val asr = mapOf(
        "encoder.int8.onnx" to "75653125bf3621d86a2b140ffd84a1c3b7610fc8cd49f2b6d70cf5786be0d085",
        "decoder.int8.onnx" to "435752764fb93c3e3e8d2537b9d008700114c7e126461e7808de30ef4aed4696",
        "joiner.int8.onnx" to "a93e0afc2c82e94d366157b4a8b5f4cba6973ddea8f36ac94010b430be7823f1",
        "tokens.txt" to "93bbbc0bae6b78c0bbb743d4aa9fded3bb5ff3aac5f0200e3a769a5a05e0fdf6",
        "license.txt" to "00879acf59280324744ee65737e5ba0cc1d5acab52d2621a016ccc4e13781b3e"
    )
    private val vad = mapOf(
        "silero.onnx" to "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31",
        "license.txt" to "ce91800b546152f0e649622facc4695c9c9c3fcf520c34ae97091408da9bfdff"
    )

    fun compatible(id: String, kind: PackKind, format: String, runtime: String, hashes: Map<String, String>): Boolean =
        voiceRuntime != null && runtime == "sherpa-onnx-2.0.3" && when (kind) {
            PackKind.ASR -> id == ASR_ID && format == "zipformer-ru-int8" && hashes == asr
            PackKind.VAD -> id == VAD_ID && format == "silero-v6.3" && hashes == vad
            PackKind.TTS -> AssistantVoice.byId(id)?.let { format == it.format && hashes == tts[it] } == true
            else -> false
        }

    /** Вызывается установщиком после проверки подписи, размеров и SHA-256 всех файлов. */
    fun smoke(packId: String, kind: PackKind, directory: File, assets: AssetManager): Boolean {
        val engine = voiceRuntime ?: return false
        return try {
            if (kind == PackKind.TTS) {
                val voice = AssistantVoice.byId(packId) ?: return false
                val phones = pronounce(directory, "Назовите количество.")
                return engine.openTts(directory, voice).use { model ->
                    val audio = model.generate(phones)
                    audio.samples.size in audio.sampleRate / 2..audio.sampleRate * 5
                }
            }
            // Фиксированный WAV из поставки модели. Тишина сама по себе не проверяет словарь ASR.
            val wav = assets.open("voice/ru.wav").use { it.readBytes() }
            val buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            val probe = FloatArray(4 * 16000) { buffer.getShort(44 + 2 * it) / 32768f }
            when (kind) {
                PackKind.ASR -> engine.openAsr(directory).use {
                    it.recognize(probe).contains("каждый новый", ignoreCase = true)
                }
                PackKind.VAD -> engine.openVad(directory).use { detector ->
                    val frame = FloatArray(SpeechSegmenter.FRAME)
                    !detector.isSpeech(frame) && (0..probe.size - frame.size step frame.size).any { offset ->
                        detector.isSpeech(probe.copyInto(frame, 0, offset, offset + frame.size))
                    }
                }
                else -> false
            }.also { ok ->
                if (!ok) Log.w("VoiceSmoke", "Проверка $kind на контрольной записи не пройдена")
            }
        } catch (e: LinkageError) {
            Log.e("VoiceSmoke", "$kind: ${e.javaClass.simpleName}")
            false
        } catch (e: RuntimeException) {
            Log.e("VoiceSmoke", "$kind: ${e.javaClass.simpleName}")
            false
        }
    }
}

internal class VoiceFailure(val kind: SpeechErrorKind) : Exception()

internal interface VoiceRuntime {
    fun openAsr(directory: File): Asr
    fun openVad(directory: File): Vad
    fun openTts(directory: File, voice: AssistantVoice): Tts

    interface Tts : AutoCloseable {
        fun generate(phones: Array<IntArray>): SpeechAudio
    }

    interface Asr : AutoCloseable {
        fun recognize(samples: FloatArray): String
    }

    interface Vad : AutoCloseable {
        fun isSpeech(frame: FloatArray): Boolean
    }
}

internal class VoiceModels(private val asr: VoiceRuntime.Asr, private val vad: VoiceRuntime.Vad) {
    fun isSpeech(frame: FloatArray) = vad.isSpeech(frame)
    fun recognize(samples: FloatArray) = asr.recognize(samples)
}

private suspend fun <T> PackAccess.hold(
    id: String,
    kind: PackKind,
    failure: SpeechErrorKind,
    action: suspend (File) -> T
): T {
    // withPack повторно сверяет хеши. Делаем отдельный запрос статуса только при отказе.
    var opened = false
    return try {
        withPack(id, kind) {
            opened = true
            action(it.directory)
        }
    } catch (e: IOException) {
        if (opened) throw e
        throw VoiceFailure(if (status(id, kind) == PackStatus.BUSY) SpeechErrorKind.BUSY else failure)
    }
}

private inline fun <T> openModel(failure: SpeechErrorKind, open: () -> T): T = try {
    open()
} catch (e: CancellationException) {
    throw e
} catch (_: RuntimeException) {
    throw VoiceFailure(failure)
}

/** Блокировка пакета действует до закрытия распознавателя, включая возврат из JNI после отмены. */
private suspend fun <T> withRecognizer(
    packs: PackAccess,
    runtime: VoiceRuntime?,
    use: suspend (VoiceRuntime, () -> VoiceRuntime.Asr) -> T
): T =
    withContext(Dispatchers.IO) {
        val engine = runtime ?: throw VoiceFailure(SpeechErrorKind.UNAVAILABLE)
        try {
            packs.hold(VoiceProfile.ASR_ID, PackKind.ASR, SpeechErrorKind.ASR_PACK) { asrDir ->
                var asr: VoiceRuntime.Asr? = null
                try {
                    use(engine) {
                        asr ?: openModel(SpeechErrorKind.ASR_PACK) { engine.openAsr(asrDir) }.also { asr = it }
                    }
                } finally {
                    asr?.close()
                }
            }
        } catch (_: LinkageError) {
            throw VoiceFailure(SpeechErrorKind.UNAVAILABLE)
        }
    }

/** У Silero есть история окон речи, поэтому для каждой фразы нужен новый детектор. */
private suspend fun <T> withDetector(
    packs: PackAccess,
    engine: VoiceRuntime,
    beforeOpen: () -> Unit,
    use: suspend (VoiceRuntime.Vad) -> T
): T = withContext(Dispatchers.IO) {
    packs.hold(VoiceProfile.VAD_ID, PackKind.VAD, SpeechErrorKind.VAD_PACK) { vadDir ->
        currentCoroutineContext().ensureActive()
        beforeOpen()
        openModel(SpeechErrorKind.VAD_PACK) { engine.openVad(vadDir) }.use { vad ->
            currentCoroutineContext().ensureActive()
            use(vad)
        }
    }
}

internal fun voiceCaptureSession(
    packs: PackAccess,
    beforeOpen: () -> Unit,
    engine: VoiceRuntime? = voiceRuntime,
    capture: suspend (VoiceRuntime.Vad, AtomicBoolean, suspend (SpeechState) -> Unit) -> FloatArray
): SpeechSession = SpeechSession { use ->
    withRecognizer(packs, engine) { runtime, recognizer ->
        use(SpeechTurn { stop, publish ->
            withDetector(packs, runtime, beforeOpen) { vad ->
                // Захват идёт параллельно с открытием ASR. До закрытия VAD дождёмся освобождения микрофона.
                coroutineScope {
                    val samples = async(Dispatchers.IO) {
                        val audio = try {
                            capture(vad, stop, publish)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Микрофон уже закрыт, хотя открытие ASR может ещё продолжаться.
                            publish(SpeechState.Error(e.speechErrorKind()))
                            throw e
                        }
                        publish(SpeechState.Recognizing)
                        audio
                    }
                    val asr = recognizer()
                    val audio = samples.await()
                    currentCoroutineContext().ensureActive()
                    asr.recognize(audio)
                }
            }
        })
    }
}

/** Для раздельных измерений открытия и декодирования в контрольных прогонах. */
internal suspend fun <T> withVoiceModels(
    packs: PackAccess,
    beforeOpen: () -> Unit = {},
    use: suspend (VoiceModels) -> T
): T = withRecognizer(packs, voiceRuntime) { runtime, recognizer ->
    withDetector(packs, runtime, beforeOpen) { vad ->
        val asr = recognizer()
        currentCoroutineContext().ensureActive()
        use(VoiceModels(asr, vad))
    }
}

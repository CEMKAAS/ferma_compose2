package com.zaroslikov.assistant.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File

internal val voiceRuntime: VoiceRuntime? = object : VoiceRuntime {
    override fun openAsr(directory: File) = Zipformer(directory)
    override fun openVad(directory: File) = Silero(directory)
    override fun openTts(directory: File, voice: AssistantVoice) = PiperVoice(directory, voice)
}

private class PiperVoice(dir: File, voice: AssistantVoice) : VoiceRuntime.Tts {
    private val tts = OfflineTts(config = OfflineTtsConfig(
        model = OfflineTtsModelConfig(
            vits = OfflineTtsVitsModelConfig(
                model = dir.resolve(voice.modelFile).path,
                tokens = dir.resolve("tokens.txt").path,
                // Для коротких подсказок важна повторяемость произношения и длительности.
                noiseScale = 0f,
                noiseScaleW = 0f
            ),
            numThreads = 2,
            provider = "cpu"
        )
    ))

    override fun generate(phones: Array<IntArray>): SpeechAudio {
        val result = tts.generateWithConfig("", GenerationConfig(phonemeCodepoints = phones))
        return SpeechAudio(result.samples, result.sampleRate)
    }

    override fun close() = tts.release()
}

private class Zipformer(dir: File) : VoiceRuntime.Asr {
    private val recognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                // Без явного типа sherpa загружает энкодер ещё раз для определения архитектуры.
                modelType = "transducer",
                transducer = OfflineTransducerModelConfig(
                    encoder = dir.resolve("encoder.int8.onnx").path,
                    decoder = dir.resolve("decoder.int8.onnx").path,
                    joiner = dir.resolve("joiner.int8.onnx").path
                ),
                tokens = dir.resolve("tokens.txt").path,
                numThreads = 2,
                provider = "cpu",
                debug = false
            ),
            decodingMethod = "greedy_search"
        )
    )

    override fun recognize(samples: FloatArray): String {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, 16000)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() = recognizer.release()
}

private class Silero(dir: File) : VoiceRuntime.Vad {
    // В Silero v6.3 при 16 кГц к каждому окну добавляются 64 отсчёта из предыдущего.
    private val overlap = 64
    private val window = FloatArray(overlap + SpeechSegmenter.FRAME)
    private val detector = Vad(
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(model = dir.resolve("silero.onnx").path),
            sampleRate = 16000, numThreads = 1, provider = "cpu", debug = false
        )
    )

    override fun isSpeech(frame: FloatArray): Boolean {
        require(frame.size == SpeechSegmenter.FRAME)
        frame.copyInto(window, overlap)
        val probability = detector.compute(window)
        check(probability in 0f..1f)
        frame.copyInto(window, 0, frame.size - overlap)
        return probability >= 0.5f
    }

    override fun close() = detector.release()
}

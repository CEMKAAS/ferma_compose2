package com.zaroslikov.assistant.llm

import android.os.Debug
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Только изолированный instrumentation target, без репозиториев приложения и бизнес-записей. */
class NativeSmokeTest {
    @Test fun invalidFileAndHandle() {
        val file = File(targetFiles(), "stage2-corrupt.gguf")
        try {
            for (data in listOf("GGUFbroken".toByteArray(), byteArrayOf(0x47, 0x47, 0x55, 0x46), unsupportedGguf())) {
                file.writeBytes(data)
                try { NativeBridge.open(file.path.toByteArray(), 2048, 2); fail("Corrupt GGUF accepted") }
                catch (e: IllegalStateException) { assertTrue(e.message!!.startsWith("MODEL:")) }
            }
        } finally { file.delete() }
        assertInvalidHandle { NativeBridge.next(-1) }
    }

    @Test fun modelSmoke() = runBlocking<Unit> {
        val file = modelFile()
        val engine = JniLlmEngine()
        try {
            sample("before-load")
            val load = engine.load(file)
            sample("after-load loadNs=$load")
            val result = generateChecked(engine, "Ответь ровно тремя русскими словами: пожелай фермеру хорошего урожая", minimumChunks = 2)
            assertTrue("Expected Russian text", result.text.any { it in 'А'..'я' || it == 'ё' || it == 'Ё' })
            assertTrue(result.promptTokens > 0)
            assertTrue(result.outputTokens > 0)
            assertFalse("Non-thinking output leaked an opening think tag", result.text.contains("<think>"))
            assertFalse("Non-thinking output leaked a closing think tag", result.text.contains("</think>"))
            val json = generateChecked(engine, "Верни только JSON-объект с единственным полем answer. Значение — одно короткое русское приветствие. Пример формата: {\"answer\":\"Привет\"}. Никакого другого текста.", json = true)
            assertTrue("Expected strict JSON containing exactly one answer string", strictAnswerJson.matches(json.text))
            val parsed = JSONObject(json.text)
            assertEquals(setOf("answer"), parsed.keys().asSequence().toSet())
            assertTrue(parsed.get("answer") is String)
            assertTrue(parsed.getString("answer").isNotBlank())
            sample("after-generate")
        } finally { engine.unload(); sample("after-unload") }
    }

    @Test fun strictJsonRejectsLenientSyntax() {
        assertTrue(strictAnswerJson.matches("{\"answer\":\"Привет\"}"))
        assertTrue(strictAnswerJson.matches(" \t\r\n{ \"answer\" : \"Привет\" }\n"))
        assertTrue(strictAnswerJson.matches("""{"answer":"\"\\\/\b\f\n\r\t\u041F"}"""))
        for (invalid in listOf(
            "{answer:\"Привет\"}", "{'answer':'Привет'}", "{\"answer\":\"Привет\"} trailing",
            "{\"answer\":\"Привет\",}", "{\"answer\":\"Привет\",\"extra\":\"x\"}",
            "{\"answer\":\"first\",\"answer\":\"second\"}", "{\"answer\":1}",
            "{\"answer\":\"line\nbreak\"}", "\u00A0{\"answer\":\"Привет\"}",
            """{"answer":"\x41"}""", """{"answer":"\u041"}""",
        )) assertFalse("Accepted invalid JSON: $invalid", strictAnswerJson.matches(invalid))
    }

    // JSONObject accepts non-JSON extensions; match the complete restricted JSON syntax first.
    private val strictAnswerJson = Regex("""[ \t\r\n]*\{[ \t\r\n]*"answer"[ \t\r\n]*:[ \t\r\n]*"(?:[^"\\\x00-\x1F]|\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4}))*"[ \t\r\n]*\}[ \t\r\n]*""")

    @Test fun contextResetAndReload() = runBlocking<Unit> {
        val file = modelFile()
        val engine = JniLlmEngine()
        try {
            engine.load(file)
            val prompt = "Ответь одним словом: привет"
            val first = generateChecked(engine, prompt)
            generateChecked(engine, "Ответь одним словом: ферма")
            val reset = generateChecked(engine, prompt)
            assertEquals(first.promptTokens, reset.promptTokens)
            assertEquals("Greedy independent turns must not retain the preceding context", first.text, reset.text)
            engine.unload()
            engine.load(file)
            assertEquals(first.text, generateChecked(engine, prompt).text)
        } finally { engine.unload() }
    }

    @Test fun concurrentRequestAndUnloadWithBlockedCollector() = runBlocking<Unit> {
        val file = modelFile()
        val engine = JniLlmEngine()
        engine.load(file)
        val received = CompletableDeferred<Unit>()
        val collection = launch {
            engine.generate("Напиши длинную историю о ферме по-русски", 384).collect {
                received.complete(Unit)
                awaitCancellation()
            }
        }
        try {
            withTimeout(180000) { received.await() }
            try { engine.generate("Привет").toList(); fail("Concurrent generation accepted") }
            catch (busy: LlmException) { assertEquals("BUSY", busy.code) }
            val start = SystemClock.elapsedRealtimeNanos()
            withTimeout(60000) { engine.unload() }
            sample("blocked-collector-unload cancelNs=${SystemClock.elapsedRealtimeNanos() - start}")
            engine.load(file)
            generateChecked(engine, "Ответь одним словом: привет")
        } finally { collection.cancelAndJoin(); engine.unload() }
    }

    @Test fun cancelDuringInference() = runBlocking<Unit> { cancelInference(mode = "cancel") }
    @Test fun cancelDuringDecode() = runBlocking<Unit> { cancelInference(mode = "decode") }
    @Test fun coroutineCancelDuringInference() = runBlocking<Unit> { cancelInference(mode = "job") }
    @Test fun unloadDuringInference() = runBlocking<Unit> { cancelInference(mode = "unload") }

    private suspend fun cancelInference(mode: String) = coroutineScope {
        val file = modelFile()
        val entered = CountDownLatch(1)
        val phase = AtomicReference("idle")
        val cancelPhase = AtomicReference("not-called")
        val observed = object : NativeCalls by JniNativeCalls {
            override fun cancel(handle: Long) {
                cancelPhase.set(phase.get())
                JniNativeCalls.cancel(handle)
            }
            override fun begin(handle: Long, user: ByteArray, maxTokens: Int, json: Boolean, choices: Int): Int {
                phase.set("prefill-call")
                if (mode != "decode") entered.countDown()
                return try { JniNativeCalls.begin(handle, user, maxTokens, json, choices) }
                finally { phase.set("idle") }
            }
            override fun next(handle: Long): ByteArray? {
                phase.set("decode-call")
                if (mode == "decode") entered.countDown()
                return try { JniNativeCalls.next(handle) } finally { phase.set("idle") }
            }
        }
        val engine = JniLlmEngine(observed)
        engine.load(file)
        val outcome = CompletableDeferred<Throwable?>()
        val collection = launch(Dispatchers.Default) {
            try {
                engine.generate("Напиши длинную историю о ферме. " + "Упомяни животных и урожай. ".repeat(40), 384).collect()
                outcome.complete(null)
            } catch (failure: Throwable) { outcome.complete(failure) }
        }
        try {
            assertTrue("Inference was not entered", withContext(Dispatchers.IO) { entered.await(180, TimeUnit.SECONDS) })
            // Даём JNI перейти к native-работе и проверяем, что вызов ещё активен.
            delay(if (mode == "decode") 1 else 20)
            val observedPhase = phase.get()
            assertEquals("Cancellation must overlap the intended JNI call", if (mode == "decode") "decode-call" else "prefill-call", observedPhase)
            val start = SystemClock.elapsedRealtimeNanos()
            when (mode) {
                "cancel", "decode" -> engine.cancel()
                "job" -> collection.cancel()
                "unload" -> withTimeout(60000) { engine.unload() }
            }
            withTimeout(60000) { collection.join() }
            sample("mode=$mode observedPhase=$observedPhase nativeCancelPhase=${cancelPhase.get()} cancelNs=${SystemClock.elapsedRealtimeNanos() - start}")
            assertEquals("Native cancellation must reach the active call", observedPhase, cancelPhase.get())
            assertTrue("Cancelled inference must not report success", outcome.await() is CancellationException)
            if (mode == "unload") engine.load(file)
            generateChecked(engine, "Ответь одним словом: привет")
        } finally { collection.cancelAndJoin(); engine.unload() }
    }

    @Test fun repeatedLoadGenerateUnload() = runBlocking<Unit> {
        val file = modelFile()
        val engine = JniLlmEngine()
        sample("cycles-baseline")
        repeat(3) { cycle ->
            try {
                sample("cycle=$cycle before-load")
                val load = engine.load(file)
                sample("cycle=$cycle loaded loadNs=$load")
                generateChecked(engine, "Ответь одним словом: привет")
                sample("cycle=$cycle generated")
            } finally { engine.unload(); sample("cycle=$cycle unloaded") }
        }
    }

    @Test fun closedNativeHandleRejected() {
        val file = modelFile()
        val handle = NativeBridge.open(file.path.toByteArray(Charsets.UTF_8), 2048, 2)
        NativeBridge.close(handle)
        assertInvalidHandle { NativeBridge.next(handle) }
        assertInvalidHandle { NativeBridge.close(handle) }
    }

    private suspend fun generateChecked(engine: LlmEngine, prompt: String, json: Boolean = false, minimumChunks: Int = 1): LlmResult {
        val chunks = StringBuilder()
        var firstVisible = 0L
        var chunkCount = 0
        val start = SystemClock.elapsedRealtimeNanos()
        var result: LlmResult? = null
        try {
            withTimeout(300000) {
                engine.generate(prompt, 128, json).collect { event ->
                    when (event) {
                        is LlmEvent.Chunk -> {
                            assertTrue("Empty streaming chunk", event.text.isNotEmpty())
                            assertStrictText(event.text)
                            chunkCount++
                            if (firstVisible == 0L) firstVisible = SystemClock.elapsedRealtimeNanos() - start
                            chunks.append(event.text)
                        }
                        is LlmEvent.Complete -> result = event.result
                    }
                }
            }
        } catch (failure: Throwable) {
            record("STAGE2_PARTIAL json=$json chunks=$chunkCount chars=${chunks.length} elapsedNs=${SystemClock.elapsedRealtimeNanos() - start} firstVisibleNs=$firstVisible error=${failure.javaClass.simpleName} code=${(failure as? LlmException)?.code} text=${JSONObject.quote(chunks.toString())}")
            throw failure
        }
        val complete = checkNotNull(result) { "No completed generation" }
        assertTrue(complete.text.isNotBlank())
        assertTrue("Expected at least $minimumChunks streaming chunks, received $chunkCount", chunkCount >= minimumChunks)
        assertStrictText(complete.text)
        assertEquals(complete.text, chunks.toString())
        val tokensPerSecond = if (complete.outputTokens > 1 && complete.lastTokenNanos > complete.ttftNanos)
            (complete.outputTokens - 1) * 1e9 / (complete.lastTokenNanos - complete.ttftNanos) else null
        sample("promptTokens=${complete.promptTokens} outputTokens=${complete.outputTokens} chunks=$chunkCount ttftNs=${complete.ttftNanos} lastTokenNs=${complete.lastTokenNanos} totalNs=${complete.totalNanos} firstVisibleNs=$firstVisible tokensPerSecond=$tokensPerSecond")
        record("STAGE2_OUTPUT json=$json text=${JSONObject.quote(complete.text)}")
        return complete
    }

    private fun assertStrictText(text: String) {
        assertFalse("Replacement character in UTF-8 output", text.contains('\uFFFD'))
        val encoded = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .encode(CharBuffer.wrap(text))
        assertEquals(text, Charsets.UTF_8.newDecoder().decode(encoded).toString())
    }

    /** GGUF с метаданными неподдерживаемой архитектуры и без тензоров. */
    private fun unsupportedGguf(): ByteArray {
        val buffer = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        fun string(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            buffer.putLong(bytes.size.toLong()).put(bytes)
        }
        buffer.put(byteArrayOf(0x47, 0x47, 0x55, 0x46)).putInt(3).putLong(0).putLong(1)
        string("general.architecture")
        buffer.putInt(8) // GGUF_TYPE_STRING
        string("stage2_unsupported")
        return buffer.array().copyOf(buffer.position())
    }

    private fun targetFiles() = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
    private fun modelFile(): File {
        val name = InstrumentationRegistry.getArguments().getString("modelFile")
        org.junit.Assume.assumeTrue("Pass modelFile for real GGUF smoke tests", name != null)
        require(name == File(name!!).name) { "modelFile must be a file name in the isolated target filesDir" }
        return File(targetFiles(), name).also { assertTrue("GGUF missing: $it", it.isFile) }
    }
    private fun assertInvalidHandle(call: () -> Any?) {
        try { call(); fail("Invalid handle accepted") }
        catch (error: IllegalStateException) { assertTrue(error.message!!.startsWith("HANDLE:")) }
    }
    private fun sample(phase: String) {
        val environment = if (Build.SUPPORTED_ABIS.contains("x86_64")) "x86_64 Emulator" else "Android ${Build.SUPPORTED_ABIS.joinToString()}"
        val model = InstrumentationRegistry.getArguments().getString("modelFile") ?: "none"
        record("STAGE2 environment=[$environment] model=$model pid=${Process.myPid()} timeNs=${SystemClock.elapsedRealtimeNanos()} phase=[$phase] pssKb=${Debug.getPss()} nativeAllocatedBytes=${Debug.getNativeHeapAllocatedSize()} nativeHeapBytes=${Debug.getNativeHeapSize()} nativeFreeBytes=${Debug.getNativeHeapFreeSize()}")
    }
    private fun record(line: String) {
        println(line)
        Log.i("FermaStage2", line)
    }
}

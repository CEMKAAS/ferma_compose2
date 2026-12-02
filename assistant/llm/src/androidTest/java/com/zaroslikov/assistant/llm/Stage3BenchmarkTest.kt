package com.zaroslikov.assistant.llm

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** Изолированный dry-run: получает только подготовленный prompt, не обращается к бизнес-данным. */
class Stage3BenchmarkTest {
    @Test fun benchmark() {
        val args = InstrumentationRegistry.getArguments()
        val files = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        fun localFile(argument: String, fallback: String? = null): File {
            val name = args.getString(argument) ?: fallback ?: error("Pass $argument")
            require(name == File(name).name) { "$argument must be a filesDir file name" }
            return File(files, name)
        }
        val model = localFile("modelFile")
        val input = localFile("inputFile", "stage3-input.jsonl")
        val output = localFile("outputFile", "stage3-output.jsonl")
        val interactive = args.getString("interactive") == "true"
        val timeoutSeconds = args.getString("timeoutSeconds")?.toLong() ?: 180L
        require(timeoutSeconds in 1L..600L)
        require(input != output && model != output)
        assertTrue("Missing model", model.isFile)
        if (!interactive) assertTrue("Missing input", input.isFile)
        val requests = if (interactive) sequence {
            // The host atomically publishes one request at a time. No future turns
            // or gold state are present; each next prompt uses the actual reply.
            val inbox = File(files, "stage3-request.json")
            val done = File(files, "stage3-done")
            var lastRequest = SystemClock.elapsedRealtime()
            while (!done.exists()) {
                if (inbox.isFile) {
                    val request = inbox.readText(Charsets.UTF_8)
                    check(inbox.delete()) { "Cannot acknowledge request" }
                    yield(request)
                    // Active generation is not input idle time.
                    lastRequest = SystemClock.elapsedRealtime()
                } else {
                    check(SystemClock.elapsedRealtime() - lastRequest < 600000) { "Interactive input idle timeout" }
                    SystemClock.sleep(50)
                }
            }
        } else input.readLines(Charsets.UTF_8).asSequence()
        val loadStart = SystemClock.elapsedRealtimeNanos()
        val handle = NativeBridge.open(model.canonicalPath.toByteArray(Charsets.UTF_8), 2048, 2)
        val loadMs = (SystemClock.elapsedRealtimeNanos() - loadStart) / 1e6
        val timer = Executors.newSingleThreadScheduledExecutor()
        var count = 0
        try {
            output.bufferedWriter(Charsets.UTF_8).use { writer ->
                requests.filter { it.isNotBlank() }.forEach { line ->
                        val request = JSONObject(line)
                        val raw = ByteArrayOutputStream()
                        val row = JSONObject().put("id", request.getString("id"))
                            .put("raw_output", "").put("input_tokens", JSONObject.NULL)
                            .put("output_tokens", 0).put("ttft_ms", JSONObject.NULL)
                            .put("last_token_ms", JSONObject.NULL).put("first_visible_chunk_ms", JSONObject.NULL)
                            .put("generation_ms", JSONObject.NULL).put("tokens_per_second", JSONObject.NULL)
                            .put("error", JSONObject.NULL).put("model_load_ms", loadMs)
                            .put("request_timeout_ms", timeoutSeconds * 1000)
                        NativeBridge.reset(handle)
                        var tokens = 0
                        var first = 0L
                        var last = 0L
                        val start = SystemClock.elapsedRealtimeNanos()
                        val expired = AtomicBoolean(false)
                        val watchdogLock = Any()
                        var active = true
                        val watchdog = timer.schedule({
                            synchronized(watchdogLock) {
                                if (active) {
                                    expired.set(true)
                                    NativeBridge.cancel(handle)
                                }
                            }
                        }, timeoutSeconds, TimeUnit.SECONDS)
                        try {
                            row.put("input_tokens", NativeBridge.begin(handle,
                                request.getString("prompt").toByteArray(Charsets.UTF_8), 384, false))
                            while (true) {
                                val piece = NativeBridge.next(handle) ?: break
                                last = SystemClock.elapsedRealtimeNanos() - start
                                if (tokens++ == 0) first = last
                                require(raw.size() + piece.size <= 65536) { "OUTPUT: exceeds 64 KiB" }
                                raw.write(piece)
                                val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                val chars = CharBuffer.allocate(raw.size())
                                val result = decoder.decode(ByteBuffer.wrap(raw.toByteArray()), chars, false)
                                if (result.isError) result.throwException()
                                if (chars.position() > 0 && row.isNull("first_visible_chunk_ms")) {
                                    row.put("first_visible_chunk_ms", last / 1e6)
                                }
                            }
                        } catch (error: Exception) {
                            row.put("error", if (expired.get()) "TIMEOUT: generation" else error.message ?: error.javaClass.simpleName)
                        } finally {
                            synchronized(watchdogLock) {
                                active = false
                                watchdog.cancel(false)
                            }
                            NativeBridge.reset(handle)
                        }
                        row.put("generation_ms", (SystemClock.elapsedRealtimeNanos() - start) / 1e6)
                        row.put("output_tokens", tokens)
                        if (tokens > 0) row.put("ttft_ms", first / 1e6).put("last_token_ms", last / 1e6)
                        if (tokens > 1 && last > first) row.put("tokens_per_second", (tokens - 1) * 1e9 / (last - first))
                        try {
                            row.put("raw_output", Charsets.UTF_8.newDecoder()
                                .decode(ByteBuffer.wrap(raw.toByteArray())).toString())
                        } catch (error: Exception) {
                            row.put("raw_output", JSONObject.NULL)
                            row.put("raw_output_bytes", org.json.JSONArray(raw.toByteArray().map { it.toInt() and 255 }))
                            row.put("utf8_error", "UTF8: incomplete or invalid output; see raw_output_bytes")
                            if (row.isNull("error")) row.put("error", row.getString("utf8_error"))
                        }
                        writer.append(row.toString()).append('\n')
                        writer.flush()
                        count++
                }
            }
            assertTrue("Input must contain at least one request", count > 0)
        } finally {
            timer.shutdownNow()
            NativeBridge.close(handle)
        }
    }
}

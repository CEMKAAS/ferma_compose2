package com.zaroslikov.assistant.llm

import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FakeEngineTest {
    @Test fun russianAndJson() = runBlocking {
        val engine = FakeLlmEngine()
        engine.load(File("unused"))
        assertEquals("Привет", (engine.generate("Привет").toList().last() as LlmEvent.Complete).result.text)
        assertEquals("{\"answer\":\"Привет\"}", (engine.generate("Привет", json=true).toList().last() as LlmEvent.Complete).result.text)
        engine.unload()
        try { engine.generate("x").toList(); fail("Unloaded engine must reject generation") } catch (_: IllegalStateException) {}
        engine.load(File("unused"))
        assertEquals(2, engine.generate("x").toList().size)
    }
}

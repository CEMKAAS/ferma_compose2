package com.zaroslikov.assistant.data.history

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomChatHistoryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val name = "history-test-${UUID.randomUUID()}.db"

    @get:Rule val helper = MigrationTestHelper(instrumentation, HistoryDatabase::class.java)

    private fun database() = Room.databaseBuilder(context, HistoryDatabase::class.java, name)
        .addMigrations(HISTORY_MIGRATION_1_2)
        .build()

    private inline fun <T> HistoryDatabase.use(block: (HistoryDatabase) -> T): T =
        try { block(this) } finally { close() }

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun migrationKeepsOrderedMessagesWithoutCreatingDrafts() = runBlocking {
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO chat_session(projectId,lease) VALUES(7,'old')")
            db.execSQL("INSERT INTO chat_message(projectId,position,payload) VALUES(7,1,'Ответ'),(7,0,'Вопрос')")
        }
        helper.runMigrationsAndValidate(name, 2, true, HISTORY_MIGRATION_1_2).close()
        database().use { db ->
            val chat = db.history().open(7)
            assertEquals(listOf("Вопрос", "Ответ"), chat.messages)
            assertNotEquals("old", chat.lease)
            assertNull(chat.context)
        }
    }

    @Test
    fun reopeningKeepsOrderAndRejectsLateSaveAndClear() = runBlocking {
        val messages = listOf("Да", "Один", "Да")
        val old = database().use { db ->
            val history = db.history()
            val old = history.open(1).lease
            assertTrue(history.save(1, old, messages, "черновик"))
            old
        }
        database().use { db ->
            val history = db.history()
            val chat = history.open(1)
            assertNotEquals(old, chat.lease)
            assertEquals(messages, chat.messages)
            assertEquals("черновик", chat.context)
            assertFalse(history.save(1, old, listOf("поздний ответ"), null))
            assertFalse(history.clear(1, old, "поздняя очистка"))
            assertEquals(chat, history.open(1).copy(lease = chat.lease))
        }
    }

    @Test
    fun clearAndProjectRemovalInvalidateWritersWithoutChangingNeighbours() = runBlocking {
        database().use { db ->
            val history = db.history()
            val first = history.open(1).lease
            val second = history.open(2).lease
            assertTrue(history.save(1, first, listOf("первый"), "А"))
            assertTrue(history.save(2, second, listOf("второй"), "Б"))
            assertFalse(history.save(2, first, emptyList(), null))
            assertTrue(history.clear(1, first, "next"))
            assertFalse(history.save(1, first, listOf("старый ответ"), null))
            assertTrue(history.save(1, "next", listOf("новая сессия"), "В"))
            history.deleteForProject(1)
            assertFalse(history.save(1, "next", listOf("удалено"), "Г"))
            val empty = history.open(1)
            assertTrue(empty.messages.isEmpty())
            assertNull(empty.context)
            val neighbour = history.open(2)
            assertEquals(listOf("второй"), neighbour.messages)
            assertEquals("Б", neighbour.context)
            history.clearAll()
            assertFalse(history.save(2, neighbour.lease, listOf("поздно"), null))
            assertTrue(history.open(2).messages.isEmpty())
            assertNull(history.open(2).context)
        }
    }

    @Test
    fun clearErasesContextAndMessagesTogether() = runBlocking {
        database().use { db ->
            val history = db.history()
            val lease = history.open(1).lease
            assertTrue(history.save(1, lease, listOf("вопрос"), "контекст"))
            assertTrue(history.clear(1, lease, "next"))
            val after = history.open(1)
            assertTrue(after.messages.isEmpty())
            assertNull(after.context)
        }
    }

    @Test
    fun updatingOneMessageAndAppendingKeepsEarlierRows() = runBlocking {
        database().use { db ->
            val history = db.history()
            val key = history.open(2).lease
            assertTrue(history.save(2, key, listOf("реплика", "карточка"), "вопрос"))
            assertTrue(history.save(2, key, listOf(null, "подтверждено", "ответ"), null))
            val saved = history.open(2)
            assertEquals(listOf("реплика", "подтверждено", "ответ"), saved.messages)
            assertNull(saved.context)
        }
    }

    @Test
    fun oversizedRowRollsBackTheWholeSnapshot() = runBlocking {
        database().use { db ->
            val history = db.history()
            val lease = history.open(1).lease
            assertTrue(history.save(1, lease, listOf("старое"), "А"))
            val result = runCatching { history.save(1, lease, listOf("я".repeat(300_000)), "Б") }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            val after = history.open(1)
            assertEquals(listOf("старое"), after.messages)
            assertEquals("А", after.context)
        }
    }
}

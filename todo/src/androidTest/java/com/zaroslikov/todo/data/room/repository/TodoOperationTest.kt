package com.zaroslikov.todo.data.room.repository

import android.os.SystemClock
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.todo.data.room.database.TodoDatabase
import com.zaroslikov.todo.data.room.table.TodoCommentTable
import com.zaroslikov.todo.data.room.table.TodoListTable
import com.zaroslikov.todo.data.room.table.TodoTaskLinkTable
import com.zaroslikov.todo.domain.model.TodoRepeatPeriod
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoConflict
import com.zaroslikov.todo.domain.repository.TodoOperation
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class TodoOperationTest {
    private lateinit var db: TodoDatabase
    private lateinit var repo: TodoOperationRepositoryImpl
    private val dao get() = db.todoTaskDao()
    private val add = TodoChange.Add(1, "Огород", "Полить", null)
    private val date = LocalDate.of(2026, 12, 19)
    private val created = "2026-01-01T10:00"

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, TodoDatabase::class.java
        ).build()
        repo = TodoOperationRepositoryImpl(db, TodoTaskRepositoryImpl(
            db, dao, db.todoStatusDao(), db.todoListDao(), db.todoTagDao(), db.todoSectionDao()
        ))
        db.todoListDao().insertList(TodoListTable(id = 1, idPT = 7, title = "Огород", createdAt = created))
        db.todoListDao().insertList(TodoListTable(id = 2, idPT = 8, title = "Огород", createdAt = created))
        Unit
    }

    @After fun close() = db.close()

    private suspend fun prepare(id: String, change: TodoChange, project: Long = 7) =
        TodoOperation(id, "chat", project, change, repo.snapshot(project, change), SystemClock.elapsedRealtime())

    private suspend fun conflict(block: suspend () -> Unit) {
        try {
            block()
            fail("Ожидался конфликт")
        } catch (_: TodoConflict) {
            // Отказ до изменения данных.
        }
    }

    @Test fun replayRecoveryAndUndoAreScoped() = runBlocking {
        val op = prepare("add", add)
        val result = repo.commit(op)
        assertEquals(result, repo.commit(op))
        assertEquals(result.taskId, dao.getAllForExport().single().id)
        assertEquals(result, repo.unreported(7).single())
        assertNull(repo.receipt(8, "add"))
        conflict { repo.commit(op.copy(sessionId = "other")) }
        conflict { repo.snapshot(8, add) }
        conflict { repo.snapshot(8, TodoChange.Undo("add")) }
        repo.acknowledge(7, "add")
        assertTrue(repo.unreported(7).isEmpty())
        val undo = prepare("undo", TodoChange.Undo("add"))
        assertEquals("add", repo.commit(undo).originalId)
        assertEquals(result.taskId, repo.commit(undo).taskId)
        assertNull(dao.getTask(result.taskId))
        assertNull(db.todoOperationDao().destination(7))
        conflict { repo.snapshot(7, TodoChange.Undo("add")) }
    }

    @Test fun changesRestorePreviousValuesAndRejectStaleSnapshot() = runBlocking {
        val id = repo.commit(prepare("add", add)).taskId
        val before = dao.getTask(id)
        val done = TodoChange.Done(id, add.title, true)
        val stale = prepare("stale", done)
        repo.commit(prepare("due", TodoChange.Due(id, add.title, date)))
        assertEquals(date.toString(), dao.getTask(id)?.dueDate)
        conflict { repo.commit(stale) }
        conflict { repo.snapshot(8, done) }
        repo.commit(prepare("done", done))
        assertNotNull(dao.getTask(id)?.completedAt)
        conflict { repo.snapshot(7, TodoChange.Undo("due")) }
        repo.commit(prepare("restore", TodoChange.Undo("done")))
        repo.commit(prepare("reset", TodoChange.Undo("due")))
        assertEquals(before, dao.getTask(id))
    }

    @Test fun cascadesLinksAndRecurrenceAreRejected() = runBlocking {
        val id = repo.commit(prepare("add", add)).taskId
        val undo = prepare("undo", TodoChange.Undo("add"))
        db.todoCommentDao().insertComment(TodoCommentTable(taskId = id, text = "Вода", createdAt = created))
        conflict { repo.commit(undo) }
        val done = TodoChange.Done(id, add.title, true)
        val task = requireNotNull(dao.getTask(id))
        dao.updateTask(task.copy(repeatPeriod = TodoRepeatPeriod.DAY, dueDate = date.toString()))
        conflict { repo.snapshot(7, done) }
        dao.updateTask(task)
        val op = prepare("done", done)
        val second = repo.commit(prepare("another", add)).taskId
        db.todoLinkDao().insertLink(TodoTaskLinkTable(taskId = second, linkedTaskId = id))
        conflict { repo.commit(op) }
        assertEquals(task, dao.getTask(id))
        assertEquals(1, db.todoCommentDao().getAllForExport().size)
    }

    @Test fun journalFailureRollsBackTaskAndDestination() = runBlocking {
        val op = prepare("add", add)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_op BEFORE INSERT ON todo_operation BEGIN SELECT RAISE(ABORT, 'journal'); END"
        )
        assertTrue(runCatching { repo.commit(op) }.isFailure)
        assertTrue(dao.getAllForExport().isEmpty())
        assertNull(db.todoOperationDao().destination(7))
        assertNull(repo.receipt(7, op.operationId))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_op")
        assertTrue(repo.commit(op).taskId > 0)
    }

    @Test fun identicalRestoreAndProjectRecreationInvalidateCards() = runBlocking {
        val backup = TodoBackupRepositoryImpl(db)
        val id = repo.commit(prepare("add", add)).taskId
        val oldDue = prepare("due", TodoChange.Due(id, add.title, date))
        val oldAdd = prepare("second", add)
        val data = backup.export()
        backup.import(data, setOf(7, 8))
        conflict { repo.commit(oldDue) }
        conflict { repo.commit(oldAdd) }
        val other = add.copy(listId = 2)
        val oldOther = prepare("other", other, 8)
        val valid = prepare("valid", add)
        backup.deleteForProject(8)
        db.todoListDao().insertList(TodoListTable(id = 2, idPT = 8, title = "Огород", createdAt = created))
        conflict { repo.commit(oldOther) }
        assertTrue(repo.commit(valid).taskId > 0)
    }

    @Test fun backupAndProjectDeletionDoNotRecreateReceipts() = runBlocking {
        val backup = TodoBackupRepositoryImpl(db)
        repo.commit(prepare("one", add))
        repo.commit(prepare("two", add.copy(listId = 2), 8))
        val data = backup.export()
        backup.deleteForProject(7)
        assertNull(repo.receipt(7, "one"))
        assertNotNull(repo.receipt(8, "two"))
        assertEquals(2L, dao.getAllForExport().single().listId)
        backup.import(data, setOf(7, 8))
        assertEquals(2, dao.getAllForExport().size)
        assertNull(repo.receipt(8, "two"))
        repo.commit(prepare("new", add))
        backup.clearAll()
        assertTrue(repo.unreported(7).isEmpty())
        assertTrue(dao.getAllForExport().isEmpty())
    }
}

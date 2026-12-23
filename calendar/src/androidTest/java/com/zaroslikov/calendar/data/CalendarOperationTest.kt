package com.zaroslikov.calendar.data

import android.os.SystemClock
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarConflict
import com.zaroslikov.calendar.domain.CalendarDraft
import com.zaroslikov.calendar.domain.CalendarOperation
import com.zaroslikov.calendar.domain.CalendarRepeat
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CalendarOperationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, CalendarDatabase::class.java)
    private val db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, CalendarDatabase::class.java).build()
    private val ops = CalendarOperationRepositoryImpl(db)
    private val backup = CalendarBackupRepositoryImpl(db)
    private val date = LocalDate.of(2026, 12, 31)
    private val add = CalendarChange.Add("Встреча", date, LocalTime.of(9, 15))

    @After fun close() = db.close()

    private suspend fun prepare(change: CalendarChange, project: Long = 1) = CalendarOperation(
        UUID.randomUUID().toString(), "session", project, change, ops.snapshot(project, change),
        SystemClock.elapsedRealtime()
    )

    private suspend fun conflict(block: suspend () -> Unit) {
        assertTrue(runCatching { block() }.exceptionOrNull() is CalendarConflict)
    }

    @Test fun migrationPreservesSeriesAndExceptions() {
        val name = "calendar-migration-1-2"
        helper.createDatabase(name, 1).use {
            it.execSQL("INSERT INTO calendar_series VALUES(9,1,'Серия','2026-03-20',NULL,'','weekly',NULL)")
            it.execSQL("INSERT INTO calendar_exception VALUES(9,'2026-03-27',NULL,NULL,NULL,NULL)")
        }
        helper.runMigrationsAndValidate(name, 2, true, CALENDAR_MIGRATION_1_2).use { sql ->
            sql.query("SELECT calendar_series.title FROM calendar_series JOIN calendar_exception ON id=seriesId WHERE id=9").use {
                assertTrue(it.moveToFirst())
                assertEquals("Серия", it.getString(0))
            }
            sql.query("SELECT * FROM calendar_operation").use { assertEquals(0, it.count) }
        }
    }

    @Test fun replayDeliveryAndUndoAreScoped() = runBlocking {
        val op = prepare(add)
        val result = ops.commit(op)
        assertEquals(result, ops.commit(op))
        assertEquals(result.eventId, backup.export().series.single().id)
        assertEquals(result, ops.unreported(1).single())
        assertNull(ops.receipt(2, op.operationId))
        conflict { ops.commit(op.copy(sessionId = "other")) }
        conflict { ops.acknowledge(2, op.operationId) }
        ops.acknowledge(1, op.operationId)
        assertTrue(ops.unreported(1).isEmpty())
        val undo = CalendarChange.Undo(op.operationId)
        conflict { prepare(undo, 2) }
        val cancel = prepare(undo)
        assertEquals(result.eventId, ops.commit(cancel).eventId)
        assertEquals(op.operationId, ops.commit(cancel).originalId)
        assertTrue(backup.export().series.isEmpty())
        conflict { prepare(undo) }
    }

    @Test fun moveDeleteAndUndoRespectExactContents() = runBlocking {
        val ui = CalendarRepositoryImpl(db)
        val before = CalendarDraft(add.title, date, add.time, "Заметка")
        ui.save(1, null, before)
        val id = backup.export().series.single().id
        val move = CalendarChange.Move(id, add.title, date.plusDays(2), null, before)
        conflict { prepare(move, 2) }
        val stale = prepare(move)
        ui.save(1, id, before.copy(note = "Исправлено"))
        conflict { ops.commit(stale) }
        conflict { prepare(move) }
        ui.save(1, id, before)
        val moved = ops.commit(prepare(move))
        assertEquals(before.copy(date = move.date, time = null), ops.single(1, id))
        ops.commit(prepare(CalendarChange.Undo(moved.operationId, before)))
        assertEquals(before, ops.single(1, id))
        val deleted = ops.commit(prepare(CalendarChange.Delete(id, add.title, before)))
        assertNull(ops.single(1, id))
        conflict { prepare(CalendarChange.Undo(deleted.operationId, before.copy(note = ""))) }
        ops.commit(prepare(CalendarChange.Undo(deleted.operationId, before)))
        assertEquals(before, ops.single(1, id))
    }

    @Test fun recurrenceAndExternalChangesAreProtected() = runBlocking {
        val receipt = ops.commit(prepare(add))
        val id = receipt.eventId
        val original = requireNotNull(ops.single(1, id))
        val undo = prepare(CalendarChange.Undo(receipt.operationId))
        val repeated = original.copy(repeat = CalendarRepeat.DAILY)
        CalendarRepositoryImpl(db).save(1, id, repeated)
        assertNull(ops.single(1, id))
        conflict { prepare(CalendarChange.Delete(id, add.title, repeated)) }
        conflict { ops.commit(undo) }
        db.calendarDao().putException(CalendarExceptionRow(id, date.toString(), null, null, null, null))
        db.calendarDao().updateSeries(original.toSeriesRow(1, id))
        assertNull(ops.single(1, id))
        conflict { ops.commit(undo) }
        assertEquals(1, backup.export().exceptions.size)
    }

    @Test fun journalFailureRollsBackInsertion() = runBlocking {
        val op = prepare(add)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_log BEFORE INSERT ON calendar_operation
            BEGIN SELECT RAISE(ABORT, 'reject_log'); END
        """.trimIndent())
        val error = runCatching { ops.commit(op) }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("reject_log"))
        assertNull(ops.receipt(1, op.operationId))
        assertTrue(backup.export().series.isEmpty())
    }

    @Test fun replacementInvalidatesOldButtonsAndClearsJournal() = runBlocking {
        val stale = prepare(add)
        val unrelated = prepare(add, 2)
        val first = ops.commit(prepare(add))
        val second = ops.commit(prepare(add, 2))
        backup.deleteForProject(1)
        assertNull(ops.receipt(1, first.operationId))
        assertEquals(second, ops.receipt(2, second.operationId))
        assertEquals(2L, ops.commit(unrelated).projectId)
        conflict { ops.commit(stale) }
        val other = prepare(add, 2)
        val saved = backup.export()
        backup.import(saved, setOf(2L))
        assertEquals(saved, backup.export())
        assertTrue(ops.unreported(2).isEmpty())
        conflict { ops.commit(other) }
        ops.commit(prepare(add))
        backup.clearAll()
        assertTrue(ops.unreported(1).isEmpty())
    }
}

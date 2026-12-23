package com.zaroslikov.crm

import android.database.sqlite.SQLiteException
import android.os.SystemClock
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.crm.data.room.database.CRM_MIGRATION_1_2
import com.zaroslikov.crm.data.room.database.CRM_MIGRATION_2_3
import com.zaroslikov.crm.data.room.database.CrmDatabase
import com.zaroslikov.crm.data.room.repository.CrmBackupRepositoryImpl
import com.zaroslikov.crm.data.room.repository.CrmOperationRepositoryImpl
import com.zaroslikov.crm.data.room.table.CrmClientTable
import com.zaroslikov.crm.domain.model.CrmClientSource
import com.zaroslikov.crm.domain.model.DomainCrmTask
import com.zaroslikov.crm.domain.repository.CrmChange
import com.zaroslikov.crm.domain.repository.CrmConflict
import com.zaroslikov.crm.domain.repository.CrmOperation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CrmOperationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "crm-operations-${UUID.randomUUID()}.db"
    private lateinit var db: CrmDatabase
    private lateinit var repo: CrmOperationRepositoryImpl
    private val sql get() = db.openHelper.writableDatabase
    private val note = CrmChange.Note(12, "Анна", "Заедет утром", LocalDate.of(2026, 12, 18))

    private fun open() {
        db = Room.databaseBuilder(context, CrmDatabase::class.java, name)
            .addMigrations(CRM_MIGRATION_1_2, CRM_MIGRATION_2_3).build()
        repo = CrmOperationRepositoryImpl(db)
    }

    @Before
    fun create() = runBlocking {
        open()
        for (project in 1L..2L) {
            db.crmClientDao().insertClient(CrmClientTable(
                id = 11 + project, idPT = project, name = "Анна", salesKey = "Анна",
                source = CrmClientSource.MANUAL, createdDate = "2026-01-15"
            ))
        }
    }

    @After
    fun close() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase(name)
    }

    private suspend fun prepare(change: CrmChange = note, project: Long = 1L) = CrmOperation(
        UUID.randomUUID().toString(), "session", project, change, repo.snapshot(project, change),
        SystemClock.elapsedRealtime()
    )

    private suspend fun conflict(action: suspend () -> Unit) {
        try {
            action()
            fail("Ожидался конфликт")
        } catch (_: CrmConflict) {
            // Изменение отклонено до записи.
        }
    }

    @Test
    fun migrationPreservesClientsAndInteractions() = runBlocking {
        val result = repo.commit(prepare())
        // Ветка календаря уже содержала дату рождения, но ещё не журнал.
        sql.execSQL("UPDATE crm_client_table SET birth_date = '2000-02-29' WHERE id = 12")
        sql.execSQL("DROP TABLE crm_operation_table")
        sql.execSQL("DROP TABLE room_master_table")
        sql.version = 2
        db.close()
        open()
        assertEquals("2000-02-29", db.crmOperationDao().active(1, 12)?.birthDate)
        assertEquals(result.interactionId, repo.getForActiveClient(1, 12, 10).single().id)
        assertTrue(repo.unreported(1).isEmpty())
        assertTrue(repo.commit(prepare()).interactionId > result.interactionId)
    }

    @Test
    fun parallelRetryRecoveryDeliveryAndUndo() = runBlocking {
        val operation = prepare()
        val receipt = List(8) { async(Dispatchers.IO) { repo.commit(operation) } }.awaitAll().distinct().single()
        assertEquals(operation.payloadHash(), receipt.payloadHash)
        conflict { repo.commit(operation.copy(change = note.copy(note = "Подмена"))) }
        conflict { repo.commit(operation.copy(sessionId = "other")) }
        db.close()
        open()
        assertEquals(receipt, repo.unreported(1).single())
        assertTrue(repo.unreported(2).isEmpty())
        assertNull(repo.receipt(2, receipt.operationId))
        conflict { repo.acknowledge(2, receipt.operationId) }
        repo.acknowledge(1, receipt.operationId)
        assertTrue(repo.unreported(1).isEmpty())
        val row = repo.getForActiveClient(1, 12, 5).single()
        assertEquals(receipt.interactionId, row.id)
        assertEquals(note.note, row.note)
        assertEquals(note.date.toString(), row.date)
        val undo = prepare(CrmChange.Undo(receipt.operationId))
        val result = repo.commit(undo)
        assertEquals(result, repo.commit(undo))
        assertEquals(receipt, repo.commit(operation))
        assertEquals(receipt.operationId, result.originalId)
        assertTrue(repo.getForActiveClient(1, 12, 5).isEmpty())
        conflict { prepare(undo.change) }
        conflict { prepare(CrmChange.Undo(result.operationId)) }
    }

    @Test
    fun activeClientOwnershipAndCardExpiry() = runBlocking {
        conflict { prepare(note, 2) }
        conflict { repo.getForActiveClient(2, 12, 5) }
        val operation = prepare()
        conflict { repo.commit(operation.copy(startedAtMs = SystemClock.elapsedRealtime() + 300_000L)) }
        db.crmClientDao().setArchived(12, true)
        conflict { repo.getForActiveClient(1, 12, 5) }
        conflict { repo.commit(operation) }
        db.crmClientDao().setArchived(12, false)
        db.crmClientDao().updateClient(12, "Мария", false, "", false, null)
        conflict { repo.commit(operation) }
        assertTrue(repo.unreported(1).isEmpty())
        assertTrue(repo.getForActiveClient(1, 12, 5).isEmpty())
    }

    @Test
    fun changedDeletedAndForeignRowsCannotBeUndone() = runBlocking {
        val receipt = repo.commit(prepare())
        val undo = prepare(CrmChange.Undo(receipt.operationId))
        conflict { prepare(undo.change, 2) }
        sql.execSQL("UPDATE crm_interaction_table SET note='изменено'")
        conflict { repo.commit(undo) }
        assertEquals("изменено", repo.getForActiveClient(1, 12, 5).single().note)
        sql.execSQL("DELETE FROM crm_interaction_table")
        conflict { repo.commit(undo) }
        assertNull(repo.receipt(1, undo.operationId))
    }

    @Test
    fun failureOfJournalRollsBackInsertAndDelete() = runBlocking {
        val first = repo.commit(prepare())
        val undo = prepare(CrmChange.Undo(first.operationId))
        sql.execSQL("""
            CREATE TRIGGER reject_receipt BEFORE INSERT ON crm_operation_table
            BEGIN SELECT RAISE(ABORT, 'test'); END
        """.trimIndent())
        for (operation in listOf(prepare(), undo)) {
            try {
                repo.commit(operation)
                fail("Ожидалась ошибка журнала")
            } catch (_: SQLiteException) {
                assertNull(repo.receipt(1, operation.operationId))
                assertEquals(first.interactionId, repo.getForActiveClient(1, 12, 5).single().id)
            }
        }
    }

    @Test
    fun importedTasksCannotReferenceClientsOfAnotherProject() = runBlocking {
        val backup = CrmBackupRepositoryImpl(db)
        val task = DomainCrmTask(id = 1, idPT = 1, clientId = 13, title = "Звонок", dueDate = "2026-01-15")
        backup.import(backup.export().copy(tasks = listOf(task)), setOf(1, 2))
        assertEquals(task.copy(clientId = null), backup.export().tasks.single())
    }

    @Test
    fun projectRemovalAndBackupReplacementDiscardLocalReceipts() = runBlocking {
        val backup = CrmBackupRepositoryImpl(db)
        repo.commit(prepare())
        val other = repo.commit(prepare(note.copy(clientId = 13), 2))
        backup.deleteForProject(1)
        assertTrue(repo.unreported(1).isEmpty())
        assertEquals(other, repo.unreported(2).single())
        backup.import(backup.export(), setOf(2L))
        assertTrue(repo.unreported(2).isEmpty())
        assertEquals(other.interactionId, repo.getForActiveClient(2, 13, 1).single().id)
    }
}

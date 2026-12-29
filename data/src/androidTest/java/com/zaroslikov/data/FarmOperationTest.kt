package com.zaroslikov.data

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.SystemClock
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.database.migration.MIGRATION_18_19
import com.zaroslikov.data.room.database.migration.MIGRATION_19_20
import com.zaroslikov.data.room.database.migration.MIGRATION_20_21
import com.zaroslikov.data.room.database.migration.MIGRATION_21_22
import com.zaroslikov.data.room.database.migration.MIGRATION_22_23
import com.zaroslikov.data.room.mapper.table.toDomainMap
import com.zaroslikov.data.room.repository.FarmOperationRepositoryImpl
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.AnimalLink
import com.zaroslikov.domain.operations.FarmCatalogItem
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmConflict
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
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
class FarmOperationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dbName = "farm-test-${UUID.randomUUID()}.db"
    private lateinit var db: AppDatabase
    private lateinit var repo: FarmOperationRepositoryImpl
    private val sql get() = db.openHelper.writableDatabase
    private val session = UUID.randomUUID().toString()
    private val farm = FarmScope(1, Suffix.RUBLE)
    private val other = FarmScope(2, Suffix.RUBLE)
    private val day = LocalDate.of(2024, 2, 29)
    private val production = FarmChange.Production("Молоко", 2.toBigDecimal(), Suffix.LITERS, day)
    private val sale = FarmChange.Sale(
        "Сыр", 2.toBigDecimal(), Suffix.KILOGRAM, day, 15.toBigDecimal(), 30.toBigDecimal(), ProductOrigin.SALE
    )
    private val expense = FarmChange.Expense(
        "Сено", 3.toBigDecimal(), Suffix.KILOGRAM, day, 10.toBigDecimal(), 30.toBigDecimal()
    )
    private val purchase = FarmChange.Animal("Маша", "Корова", AnimalSpecies.COW, false, 1, day, 500.toBigDecimal())

    private fun open() {
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23).build()
        repo = FarmOperationRepositoryImpl(db)
    }

    @Before
    fun create() = runBlocking {
        open()
        for (id in 1L..2L) {
            db.projectDao().insertProject(ProjectTable(id, "Ферма $id", "", "", true, false, null, null))
            db.settingsDao().insertSettings(
                SettingsTable(id, Suffix.RUBLE, Suffix.KILOGRAM, Suffix.LITERS, Suffix.METERS, id)
            )
        }
    }

    @After
    fun close() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase(dbName)
    }

    private suspend fun prepare(change: FarmChange, scope: FarmScope = farm) = FarmOperation(
        UUID.randomUUID().toString(), session, scope, change, repo.snapshot(scope, change), SystemClock.elapsedRealtime()
    )

    private fun number(query: String): Long = sql.query(query).use {
        assertTrue(query, it.moveToFirst())
        it.getLong(0)
    }

    private fun rows(table: String) = number("SELECT COUNT(*) FROM $table")

    private suspend fun conflict(action: suspend () -> Unit) {
        try {
            action()
            fail("Ожидался конфликт, изменения не разрешены")
        } catch (_: FarmConflict) {
            // Проверки состояния базы выполняются после конфликта.
        }
    }

    @Test
    fun migrationFrom18PreservesExistingRowsAndStartsWithEmptyJournal() = runBlocking {
        db.close()
        check(context.deleteDatabase(dbName))
        // Схема из createAllTables AppDatabase_Impl версии 18 до добавления журнала (exportSchema = false).
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { old ->
            instrumentation.context.assets.open("item_database_18.sql").bufferedReader().useLines { lines ->
                lines.forEach { old.execSQL(it) }
            }
            old.execSQL("INSERT INTO project_table(id,title,date,date_end,mode,archive) VALUES(1,'Ферма','','',1,0)")
            old.execSQL("INSERT INTO settings_table VALUES(1,13,5,8,12,1)")
            old.execSQL(
                """INSERT INTO add_table(_id,title,count,day,month,year,price,count_suffix,price_suffix,note,idPT)
                   VALUES(27,'Яйца',12,29,2,2024,0,1,13,'Прежняя запись',1)"""
            )
            old.version = 18
        }
        open()
        assertEquals(23, sql.version)
        assertEquals(27L, number("SELECT _id FROM add_table WHERE idPT=1 AND note='Прежняя запись' AND count=12"))
        assertEquals(0L, rows("farm_operation_table"))
        val saved = repo.commit(prepare(production))
        assertEquals(28L, saved.addId)
        assertEquals(saved, repo.receipt(1, saved.operationId))
        assertTrue(sql.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }

    @Test
    fun migrationFrom19RetainsPendingReceiptAndNote() = runBlocking { checkAssistantMigration(19) }

    @Test
    fun migrationFrom20RetainsNoteHistory() = runBlocking { checkAssistantMigration(20) }

    private suspend fun checkAssistantMigration(version: Int) {
        db.close()
        check(context.deleteDatabase(dbName))
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { old ->
            instrumentation.context.assets.open("item_database_18.sql").bufferedReader().useLines { lines ->
                lines.forEach { old.execSQL(it) }
            }
            old.execSQL("INSERT INTO project_table(id,title,date,date_end,mode,archive) VALUES(1,'Farm','','',1,0)")
            old.execSQL("INSERT INTO note_table VALUES(9,'Plan','Water','01.02.2026',1)")
            old.execSQL("""CREATE TABLE farm_operation_table (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL,
                addId INTEGER, saleId INTEGER, expenseId INTEGER, animalId INTEGER, countId INTEGER,
                originalId TEXT, rowHash TEXT NOT NULL, reported INTEGER NOT NULL,
                FOREIGN KEY(projectId) REFERENCES project_table(id) ON DELETE CASCADE
            )""")
            old.execSQL("CREATE INDEX index_farm_operation_table_projectId_reported ON farm_operation_table(projectId, reported)")
            old.execSQL("CREATE UNIQUE INDEX index_farm_operation_table_originalId ON farm_operation_table(originalId)")
            old.execSQL("""INSERT INTO farm_operation_table VALUES(
                'op',1,'farm.production.add','hash',17,NULL,NULL,NULL,NULL,NULL,'row',0)""")
            if (version == 20) {
                old.execSQL("ALTER TABLE farm_operation_table ADD COLUMN noteId INTEGER")
                old.execSQL("ALTER TABLE farm_operation_table ADD COLUMN previousNoteHash TEXT")
                old.execSQL("""INSERT INTO farm_operation_table(
                    operationId, projectId, tool, payloadHash, rowHash, reported, noteId, previousNoteHash)
                    VALUES('edit',1,'farm.note.edit','hash','row',1,9,'before')""")
            }
            old.version = version
        }
        open()
        assertEquals(23, sql.version)
        assertEquals(FarmReceipt("op", 1, "farm.production.add", "hash", addId = 17), repo.unreported(1).single())
        assertEquals("Water", db.farmOperationDao().note(1, 9)?.note)
        if (version == 20) {
            assertEquals(
                9L,
                number("SELECT noteId FROM farm_operation_table WHERE operationId='edit' AND previousNoteHash='before'")
            )
        }
        assertEquals(0L, rows("feed_batch"))
        assertEquals(0L, rows("recycling_interruption_table"))
        assertTrue(sql.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }

    @Test
    fun noteWritesAreIdempotentAndUndoRestoresExactlyOneOriginalRow() = runBlocking {
        val today = LocalDate.now()
        val add = prepare(FarmChange.NoteAdd("Feed", "Buy hay", today))
        val created = repo.commit(add)
        assertEquals(created, repo.commit(add))
        val id = requireNotNull(created.noteId)
        val before = requireNotNull(db.farmOperationDao().note(1, id)).toDomainMap()
        assertEquals("Buy hay", before.note)
        assertEquals(today.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")), before.date)
        val edit = prepare(FarmChange.NoteEdit(before, "Feed", "Buy grain", today))
        val edited = repo.commit(edit)
        assertEquals(edited, repo.commit(edit))
        assertEquals(id, edited.noteId)
        assertEquals("Buy grain", db.farmOperationDao().note(1, id)?.note)
        conflict { prepare(FarmChange.Undo(created.operationId)) }
        conflict { prepare(FarmChange.Undo(edited.operationId, before.copy(note = "Tampered"))) }
        conflict { prepare(FarmChange.Undo(edited.operationId)) }
        val undoEdit = prepare(FarmChange.Undo(edited.operationId, before))
        assertEquals(repo.commit(undoEdit), repo.commit(undoEdit))
        assertEquals(before, db.farmOperationDao().note(1, id)?.toDomainMap())
        val delete = prepare(FarmChange.NoteDelete(before))
        val deleted = repo.commit(delete)
        assertEquals(deleted, repo.commit(delete))
        assertEquals(0L, rows("note_table"))
        val undoDelete = prepare(FarmChange.Undo(deleted.operationId, before))
        assertEquals(repo.commit(undoDelete), repo.commit(undoDelete))
        assertEquals(before, db.farmOperationDao().note(1, id)?.toDomainMap())
        conflict { prepare(FarmChange.Undo(deleted.operationId, before)) }
        repo.commit(prepare(FarmChange.Undo(created.operationId)))
        assertEquals(0L, rows("note_table"))
        assertEquals(6, repo.unreported(1).size)
        assertTrue(repo.unreported(1).all { it.noteId == id })
    }

    @Test
    fun noteRejectsStalePreviewForeignOwnerAndReusedIdOnRestore() = runBlocking {
        sql.execSQL("INSERT INTO note_table VALUES(9,'Plan','Water','01.02.2026',1)")
        val before = requireNotNull(db.farmOperationDao().note(1, 9)).toDomainMap()
        conflict { prepare(FarmChange.NoteDelete(before.copy(idPT = 2)), other) }
        val edit = prepare(FarmChange.NoteEdit(before, "Plan", "Check feed", LocalDate.now()))
        val delete = prepare(FarmChange.NoteDelete(before))
        sql.execSQL("UPDATE note_table SET note='Manual' WHERE _id=9")
        conflict { repo.commit(edit) }
        conflict { repo.commit(delete) }
        assertEquals(0L, rows("farm_operation_table"))
        val current = before.copy(note = "Manual")
        val removed = repo.commit(prepare(FarmChange.NoteDelete(current)))
        val undo = prepare(FarmChange.Undo(removed.operationId, current))
        sql.execSQL("INSERT INTO note_table VALUES(9,'Plan','Another farm','02.02.2026',2)")
        conflict { repo.commit(undo) }
        assertEquals("Another farm", db.farmOperationDao().note(2, 9)?.note)
        assertNull(repo.receipt(1, undo.operationId))
    }

    @Test
    fun noteJournalFailureRollsBackCreateEditDeleteAndRestore() = runBlocking {
        sql.execSQL("INSERT INTO note_table VALUES(9,'Plan','Water','01.02.2026',1)")
        val before = requireNotNull(db.farmOperationDao().note(1, 9)).toDomainMap()
        val today = LocalDate.now()
        val edited = repo.commit(prepare(FarmChange.NoteEdit(before, "Now", "Water", today)))
        val current = requireNotNull(db.farmOperationDao().note(1, 9)).toDomainMap()
        sql.execSQL("""CREATE TRIGGER fail_note BEFORE INSERT ON farm_operation_table
                       BEGIN SELECT RAISE(ABORT, 'journal failure'); END""")
        for (change in listOf(
            FarmChange.NoteAdd("Plan", "New", today), FarmChange.NoteEdit(current, "New", "", today),
            FarmChange.NoteDelete(current), FarmChange.Undo(edited.operationId, before)
        )) {
            val op = prepare(change)
            try {
                repo.commit(op)
                fail(change.tool)
            } catch (e: SQLiteException) {
                assertTrue(e.toString(), e.message.orEmpty().contains("journal failure"))
            }
            assertNull(repo.receipt(1, op.operationId))
            assertEquals(1L, rows("note_table"))
            assertEquals(current, db.farmOperationDao().note(1, 9)?.toDomainMap())
        }
    }

    @Test
    fun catalogPreservesUnitsAndActualOriginsInOneProject() = runBlocking {
        repo.commit(prepare(purchase))
        repo.commit(prepare(production.copy(title = "Other"), other))
        val fields = "title,count,day,month,year,price,count_suffix,price_suffix,note,idPT"
        for (unit in listOf(8, 5, 5)) {
            sql.execSQL("INSERT INTO add_table($fields) VALUES('Milk',1,1,1,2026,0,$unit,13,'',1)")
            sql.execSQL("""INSERT INTO expenses_table($fields,is_food,is_show_food)
                VALUES('Milk',1,1,1,2026,1,$unit,13,'',1,0,0)""")
        }
        for (origin in listOf("0", "1", "2", "NULL")) {
            sql.execSQL("""INSERT INTO sale_table($fields,product_origin)
                VALUES('Sold',1,1,1,2026,1,8,13,'',1,$origin)""")
        }
        assertEquals(
            listOf(
                FarmCatalogItem("Milk", Suffix.KILOGRAM, ProductOrigin.ADD),
                FarmCatalogItem("Milk", Suffix.KILOGRAM, ProductOrigin.EXPENSES),
                FarmCatalogItem("Milk", Suffix.LITERS, ProductOrigin.ADD),
                FarmCatalogItem("Milk", Suffix.LITERS, ProductOrigin.EXPENSES),
                FarmCatalogItem("Sold", Suffix.LITERS, ProductOrigin.ADD),
                FarmCatalogItem("Sold", Suffix.LITERS, ProductOrigin.EXPENSES),
                FarmCatalogItem("Sold", Suffix.LITERS, ProductOrigin.SALE)
            ),
            repo.catalog(1)
        )
        assertEquals(listOf(FarmCatalogItem("Other", Suffix.LITERS, ProductOrigin.ADD)), repo.catalog(2))
    }

    @Test
    fun productionAndSaleReturnInsertedIdEvenWhenTriggerAddsALaterTwin() = runBlocking {
        // Прежний поиск по максимальному ID возвращал вторую строку с теми же датой, названием и количеством.
        for ((table, change) in listOf("add_table" to production, "sale_table" to sale)) {
            val columns = "title,count,day,month,year,price,count_suffix,price_suffix,idPT"
            val values = columns.split(',').joinToString(",") { "NEW.$it" }
            sql.execSQL(
                """CREATE TRIGGER twin_$table AFTER INSERT ON $table WHEN NEW.note=''
                   BEGIN INSERT INTO $table($columns,note) VALUES($values,'Другая запись'); END"""
            )
            val saved = repo.commit(prepare(change))
            assertEquals(2L, rows(table))
            assertEquals(number("SELECT _id FROM $table WHERE note=''"), saved.addId ?: saved.saleId)
            repo.commit(prepare(FarmChange.Undo(saved.operationId)))
            assertEquals(1L, rows(table))
            assertEquals(1L, number("SELECT COUNT(*) FROM $table WHERE note='Другая запись'"))
        }
    }

    @Test
    fun animalPurchaseAndUndoKeepCountAndExpenseTogether() = runBlocking {
        val saved = repo.commit(prepare(purchase))
        assertEquals(number("SELECT id FROM animal_table WHERE idPT=1 AND name='Маша'"), saved.animalId)
        assertEquals(number("SELECT id FROM animal_count_table WHERE animal_id=${saved.animalId}"), saved.countId)
        assertEquals(number("SELECT _id FROM expenses_table WHERE animalId=${saved.animalId} " +
            "AND animal_count_id=${saved.countId} AND price=500 AND idPT=1"), saved.expenseId)
        val undo = prepare(FarmChange.Undo(saved.operationId))
        val deleted = repo.commit(undo)
        assertEquals(saved.operationId, deleted.originalId)
        assertEquals(deleted, repo.commit(undo))
        assertEquals(0L, rows("animal_table") + rows("animal_count_table") + rows("expenses_table"))
        assertEquals(2L, rows("farm_operation_table"))
        conflict { repo.commit(prepare(FarmChange.Undo(saved.operationId))) }
        assertEquals(2L, rows("farm_operation_table"))
    }

    @Test
    fun duplicateRequestsRaceAndChangedPayloadConflicts() = runBlocking {
        val op = prepare(expense)
        val results = List(8) { async(Dispatchers.IO) { repo.commit(op) } }.awaitAll()
        val receipt = results.distinct().single()
        assertEquals(op.payloadHash(), receipt.payloadHash)
        assertEquals(number("SELECT _id FROM expenses_table WHERE price=10 AND price_all=30"), receipt.expenseId)
        conflict { repo.commit(op.copy(change = expense.copy(note = "Изменено"))) }
        conflict { repo.commit(op.copy(sessionId = UUID.randomUUID().toString())) }
        conflict { repo.commit(op.copy(scope = other)) }
        assertEquals(1L, rows("expenses_table"))
        assertEquals(1L, rows("farm_operation_table"))
    }

    @Test
    fun anotherProjectCannotReadAcknowledgeUndoOrLinkAnAnimal() = runBlocking {
        val saved = repo.commit(prepare(purchase))
        assertNull(repo.receipt(2, saved.operationId))
        conflict { repo.acknowledge(2, saved.operationId) }
        assertEquals(listOf(saved), repo.unreported(1))
        assertTrue(repo.unreported(2).isEmpty())
        conflict { repo.commit(prepare(FarmChange.Undo(saved.operationId), other)) }
        val link = AnimalLink(requireNotNull(saved.animalId), "Маша", "Корова", false)
        conflict { repo.commit(prepare(production.copy(animal = link), other)) }
        assertEquals(0L, rows("add_table"))
        assertEquals(1L, rows("animal_table"))
        assertEquals(1L, rows("farm_operation_table"))
    }

    @Test
    fun projectAndCurrencyAndSnapshotAreRecheckedAtCommit() = runBlocking {
        val op = prepare(production)
        sql.execSQL("UPDATE project_table SET archive=1 WHERE id=1")
        conflict { repo.commit(op) }
        sql.execSQL("UPDATE project_table SET archive=0,mode=0 WHERE id=1")
        conflict { repo.commit(op) }
        sql.execSQL("UPDATE project_table SET mode=1 WHERE id=1")
        sql.execSQL("UPDATE settings_table SET currency_suffix=16 WHERE idPT=1")
        conflict { repo.commit(op) }
        sql.execSQL("UPDATE settings_table SET currency_suffix=13 WHERE idPT=1")
        conflict { repo.commit(op.copy(startedAtMs = SystemClock.elapsedRealtime() + 600_000)) }
        assertEquals(0L, rows("add_table"))
        repo.commit(prepare(production))
        conflict { repo.commit(op) }
        assertEquals(1L, rows("add_table"))
        assertEquals(1L, rows("farm_operation_table"))
    }

    @Test
    fun saleMustMatchProjectProductOriginAndUnitAndReflectInterveningMovements() = runBlocking {
        repo.commit(prepare(production))
        val milk = sale.copy(title = production.title, suffix = Suffix.LITERS, origin = ProductOrigin.ADD)
        conflict { repo.commit(prepare(milk.copy(suffix = Suffix.KILOGRAM))) }
        conflict { repo.commit(prepare(milk.copy(origin = ProductOrigin.EXPENSES))) }
        conflict { repo.commit(prepare(milk.copy(origin = ProductOrigin.SALE))) }
        val waiting = prepare(milk)
        repo.commit(prepare(production))
        conflict { repo.commit(waiting) }
        assertEquals(0L, rows("sale_table"))
        repo.commit(prepare(milk))
        repo.commit(prepare(milk))
        assertEquals(2L, number("SELECT COUNT(*) FROM sale_table WHERE product_origin=0 AND count_suffix=8"))
    }

    @Test
    fun undoCannotDeleteExpenseUsedInFeed() = runBlocking {
        checkFeedSourceUndo(expense, 1, "expenses_table")
    }

    @Test
    fun undoCannotDeleteProductionUsedInFeed() = runBlocking {
        checkFeedSourceUndo(production, 0, "add_table")
    }

    private fun createFeedBatch() {
        sql.execSQL("""INSERT INTO feed_batch(id, projectId, name, quantity, suffix, cost, currency, created)
            VALUES(1,1,'Смесь',2,5,20,13,'2026-01-01T10:00')""")
    }

    private suspend fun checkFeedSourceUndo(change: FarmChange, origin: Int, table: String) {
        val saved = repo.commit(prepare(change))
        val source = requireNotNull(saved.expenseId ?: saved.addId)
        val undo = prepare(FarmChange.Undo(saved.operationId))
        createFeedBatch()
        sql.execSQL("""INSERT INTO feed_ingredient(batchId,sourceId,title,origin,suffix,amount,quantity,cost,allocated)
            SELECT 1,_id,title,$origin,count_suffix,1,1,10,0 FROM $table WHERE _id=$source""")
        conflict { repo.commit(undo) }
        conflict { prepare(FarmChange.Undo(saved.operationId)) }
        assertEquals(source, number("SELECT _id FROM $table"))
        assertEquals(source, number("SELECT sourceId FROM feed_ingredient"))
        assertNull(repo.receipt(1, undo.operationId))
    }

    @Test
    fun expenseUndoCannotLeaveAnOrphanAssignmentWithoutForeignKey() = runBlocking {
        val animal = repo.commit(prepare(purchase))
        val saved = repo.commit(prepare(expense))
        val undo = prepare(FarmChange.Undo(saved.operationId))
        sql.execSQL("INSERT INTO ExpensesAnimalTable(idExpenses,idAnimal,percentExpenses,idPT) " +
            "VALUES(${saved.expenseId},${animal.animalId},100,1)")
        conflict { repo.commit(undo) }
        assertEquals(2L, rows("expenses_table"))
        assertEquals(1L, rows("ExpensesAnimalTable"))
        assertNull(repo.receipt(1, undo.operationId))
    }

    @Test
    fun undoCannotDeleteEditedExpenseOrCreateFalseReceiptForMissingRow() = runBlocking {
        val saved = repo.commit(prepare(expense))
        val undo = prepare(FarmChange.Undo(saved.operationId))
        sql.execSQL("UPDATE expenses_table SET note='Вручную' WHERE _id=${saved.expenseId}")
        conflict { repo.commit(undo) }
        conflict { repo.commit(prepare(FarmChange.Undo(saved.operationId))) }
        assertEquals(1L, number("SELECT COUNT(*) FROM expenses_table WHERE note='Вручную'"))
        sql.execSQL("DELETE FROM expenses_table WHERE _id=${saved.expenseId}")
        conflict { repo.commit(undo) }
        assertNull(repo.receipt(1, undo.operationId))
        assertEquals(1L, rows("farm_operation_table"))
    }

    @Test
    fun undoRefusesCascadeToNewWeightMeasurement() = runBlocking {
        val saved = repo.commit(prepare(purchase))
        val undo = prepare(FarmChange.Undo(saved.operationId))
        sql.execSQL("INSERT INTO animal_weight_table(weight,suffix,date,animal_id,note) " +
            "VALUES('510',5,'01.03.2024',${saved.animalId},'Взвешивание')")
        conflict { repo.commit(undo) }
        assertEquals(1L, rows("animal_weight_table"))
        assertEquals(1L, rows("animal_table"))
        assertEquals(1L, rows("animal_count_table"))
        assertEquals(1L, rows("expenses_table"))
        assertNull(repo.receipt(1, undo.operationId))
    }

    @Test
    fun ignoredFinalDeleteRollsBackRemovalOfAnimalCounterAndExpense() = runBlocking {
        val saved = repo.commit(prepare(purchase))
        val undo = prepare(FarmChange.Undo(saved.operationId))
        sql.execSQL("CREATE TRIGGER keep_animal BEFORE DELETE ON animal_table BEGIN SELECT RAISE(IGNORE); END")
        conflict { repo.commit(undo) }
        assertNull(repo.receipt(1, undo.operationId))
        assertEquals(saved.animalId, number("SELECT id FROM animal_table"))
        assertEquals(saved.countId, number("SELECT id FROM animal_count_table"))
        assertEquals(saved.expenseId, number("SELECT _id FROM expenses_table"))
    }

    @Test
    fun journalFailureRollsBackEveryWriteAndUndo() = runBlocking {
        val original = repo.commit(prepare(expense))
        sql.execSQL("""CREATE TRIGGER fail_receipt BEFORE INSERT ON farm_operation_table
                       BEGIN SELECT RAISE(ABORT, 'journal failure'); END""")
        for (change in listOf(production, sale, expense, purchase, FarmChange.Undo(original.operationId))) {
            val op = prepare(change)
            try {
                repo.commit(op)
                fail("Ожидался сбой журнала для ${change.tool}")
            } catch (e: SQLiteException) {
                assertTrue(e.toString(), e.message.orEmpty().contains("journal failure"))
            }
            assertNull(repo.receipt(1, op.operationId))
            assertEquals(1L, rows("farm_operation_table"))
            assertEquals(0L, rows("add_table") + rows("sale_table") + rows("animal_table") + rows("animal_count_table"))
            assertEquals(1L, rows("expenses_table"))
            assertEquals(original.expenseId, number("SELECT _id FROM expenses_table"))
        }
    }

    @Test
    fun cancelledDeliveryAfterCommitRecoversWithoutReinsertion() = runBlocking {
        val op = prepare(sale)
        val committed = CompletableDeferred<FarmReceipt>()
        val delivery = launch {
            committed.complete(repo.commit(op))
            awaitCancellation()
        }
        val saved = committed.await()
        delivery.cancelAndJoin()
        db.close()
        open()
        assertEquals(listOf(saved), repo.unreported(1))
        assertEquals(saved, repo.receipt(1, op.operationId))
        assertEquals(saved, repo.commit(op))
        assertEquals(1L, rows("sale_table"))
        repo.acknowledge(1, op.operationId)
        db.close()
        open()
        assertTrue(repo.unreported(1).isEmpty())
        assertEquals(saved, repo.receipt(1, op.operationId))
    }

    @Test
    fun projectReplacementDoesNotAttachOldReceiptToRestoredIds() = runBlocking {
        val saved = repo.commit(prepare(production))
        db.projectDao().clearAndInsertAllProjectTableForImport(
            listOf(ProjectTable(1, "Другое хозяйство", "", "", true, false, null, null))
        )
        assertNull(repo.receipt(1, saved.operationId))
        assertTrue(repo.unreported(1).isEmpty())
        assertEquals(0L, rows("add_table"))
        assertEquals(0L, rows("farm_operation_table"))
    }
}

package com.zaroslikov.data.room

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.database.migration.MIGRATION_18_19
import com.zaroslikov.data.room.repository.RecyclingRepositoryImpl
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecyclingReceiptTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = "2026-12-01T10:00"
    private val batch = DomainRecycling(day = 1, month = 12, year = 2026, idPT = 1)
    private val milk = DomainWriteOffTable(
        title = "Молоко", count = 6.0, countSuffix = Suffix.LITERS, productOrigin = ProductOrigin.ADD,
        day = 1, month = 12, year = 2026, status = true, note = "", idPT = 1
    )
    private val curd = DomainRecyclingProduct(
        title = "Творог", count = 0.0, countSuffix = Suffix.KILOGRAM, idPT = 1
    )

    private suspend fun AppDatabase.seed() {
        projectDao().insertProject(ProjectTable(
            id = 1, title = "Ферма", date = "", dateEnd = "", mode = true, archive = false,
            imagePath = null, currentIcon = null
        ))
    }

    private fun inMemory(test: suspend (AppDatabase, RecyclingRepositoryImpl) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            db.seed()
            test(db, RecyclingRepositoryImpl(db.recyclingDao()))
        } finally {
            db.close()
        }
    }

    @Test
    fun unknownQuantityNeverCreatesStock() = inMemory { db, repo ->
        repo.insertRecycling(batch, listOf(curd), listOf(milk), now)
        val output = repo.getAllRecyclingProductsForExport().first().single()
        assertFalse(output.isCompleted)
        assertFalse(repo.completeRecyclingProduct(output.id, 1, 12, 2026, 12, 0))
        assertTrue(db.addDao().getAllAddTableForExport().first().isEmpty())
    }

    @Test
    fun dueCompletionIsScopedAndNeverPostsIntoArchivedProjects() = inMemory { db, repo ->
        val other = ProjectTable(
            id = 2, title = "Другая ферма", date = "", dateEnd = "", mode = true, archive = false,
            imagePath = null, currentIcon = null
        )
        db.projectDao().insertProject(other)
        val tomorrow = curd.copy(count = 1.0, readyDay = 2, readyMonth = 12, readyYear = 2026)
        for (project in listOf(1L, 2L)) {
            repo.insertRecycling(batch.copy(idPT = project), listOf(tomorrow.copy(idPT = project)),
                listOf(milk.copy(idPT = project)), now)
        }
        val due = "2026-12-02T10:00"
        repo.completeDueRecycling(due, 1)
        assertEquals(1L, db.addDao().getAllAddTableForExport().first().single().idPT)
        db.projectDao().updateProject(other.copy(archive = true))
        repo.completeDueRecycling(due, 2)
        repo.completeDueRecycling(due)
        assertFalse(repo.getRecyclingList(2).first().single().products.single().isCompleted)
        db.projectDao().updateProject(other)
        repo.completeDueRecycling(due)
        assertEquals(2, db.addDao().getAllAddTableForExport().first().size)
    }

    @Test
    fun wizardUsesStartTimeAndRejectsFutureStartsAndEarlyReceipts() = inMemory { db, repo ->
        db.recyclingDao().insertProduct(AddTable(
            title = milk.title, count = 0.3, countSuffix = Suffix.LITERS,
            price = 60.0, priceSuffix = Suffix.RUBLE, day = 1, month = 12, year = 2026,
            idPT = 1, category = null, animalId = null, note = ""
        ))
        val outputs = listOf(curd.copy(count = 0.05), curd.copy(title = "Сыр", manualReceipt = true))
        val materials = listOf(milk.copy(count = 0.1 + 0.2))
        val start = batch.copy(startHour = 9, startMinute = 47)
        val before = "2026-12-01T09:46"
        assertEquals(0L, repo.insertRecyclingFromStock(start, outputs, materials, before))
        assertTrue(repo.getRecyclingList(1).first().isEmpty())
        val id = repo.insertRecyclingFromStock(start, outputs, materials, now)
        val products = repo.getRecyclingList(1).first().single().products
        val immediate = products.single { it.isCompleted }
        assertEquals(9, immediate.readyHour)
        assertEquals(47, immediate.readyMinute)
        val receipt = listOf(products.single { !it.isCompleted }.copy(count = 0.01))
        assertFalse(repo.receiveRecycling(id, 1, receipt, before))
        assertTrue(repo.receiveRecycling(id, 1, receipt, now))
    }

    @Test
    fun stockCheckUsesCurrentBalanceOriginAndCompatibleUnits() = inMemory { db, repo ->
        db.recyclingDao().insertProduct(AddTable(
            title = milk.title, count = 6000.0, countSuffix = Suffix.MILLILITRES,
            price = 0.06, priceSuffix = Suffix.RUBLE, day = 1, month = 12, year = 2026,
            idPT = 1, category = null, animalId = null, note = ""
        ))
        assertEquals(0.06, repo.getRecyclingSources(1).first().single().price, 0.0)
        assertTrue(repo.getRecyclingSources(2).first().isEmpty())
        val plan = listOf(curd.copy(manualReceipt = true))
        suspend fun create(vararg raw: DomainWriteOffTable) =
            repo.insertRecyclingFromStock(batch, plan, raw.toList(), now)
        assertEquals(0L, create(milk.copy(productOrigin = ProductOrigin.EXPENSES)))
        assertEquals(0L, create(milk.copy(countSuffix = Suffix.KILOGRAM)))
        assertEquals(0L, create(milk, milk.copy(count = 1.0, countSuffix = Suffix.MILLILITRES)))
        assertTrue(create(milk) > 0)
        assertEquals(0L, create(milk))
        assertEquals(1, repo.getRecyclingList(1).first().single().ingredients.size)
    }

    @Test
    fun manualReceiptIsPartialAtomicAndKeepsLinkedRows() = inMemory { db, repo ->
        val planned = curd.copy(manualReceipt = true, useRelativeTime = true,
            readyDay = 2, readyMonth = 12, readyYear = 2026)
        val id = repo.insertRecycling(batch, listOf(planned,
            planned.copy(title = "Сыр", count = 2.0),
            planned.copy(title = "Сливки", manualReceipt = false, count = 1.0, unitPrice = 80.0)
        ), listOf(milk), now)
        repo.completeDueRecycling("2026-12-03T11:00")
        val rows = repo.getRecyclingList(1).first().single().products
        assertEquals("Сливки", rows.single { it.isCompleted }.title)
        assertEquals(80.0, db.addDao().getAllAddTableForExport().first().single().price, 0.0)
        val first = rows.single { it.title == "Творог" }.copy(count = 0.95, unitPrice = 300.0)
        val second = rows.single { it.title == "Сыр" }
        assertTrue(second.useRelativeTime)
        assertFalse(repo.completeRecyclingProduct(second.id, 4, 12, 2026, 9, 0))
        repo.updateRecyclingDeadlines(id, 1, listOf(second.copy(readyDay = 4)))
        assertEquals(4, db.recyclingDao().getRecyclingProductOnce(second.id)?.readyDay)
        assertFalse(repo.receiveRecycling(id, 2, listOf(first), now))
        assertFalse(repo.receiveRecycling(id, 1, listOf(first, first), now))
        assertFalse(repo.receiveRecycling(id, 1, listOf(first, second.copy(count = 0.0)), now))
        assertFalse(repo.receiveRecycling(id, 1, listOf(first.copy(id = 0)), now))
        assertEquals(1, db.addDao().getAllAddTableForExport().first().size)
        val extra = curd.copy(title = "Сыворотка", countSuffix = Suffix.LITERS, count = 4.0)
        val receipt = listOf(first, extra)
        assertTrue(repo.receiveRecycling(id, 1, receipt, now))
        assertFalse(repo.receiveRecycling(id, 1, receipt, now))
        val stock = db.addDao().getAllAddTableForExport().first()
        assertEquals(3, stock.size)
        val add = stock.single { it.title == first.title }
        assertEquals(0.95, add.count, 0.0)
        assertEquals(300.0, add.price, 0.0)
        assertEquals(1, db.recyclingDao().getIngredients(id).size)
        repo.updateRecyclingNote(id, 1, "Новый текст")
        repo.updateRecyclingPrices(id, 1, mapOf(first.id to 333.0))
        assertEquals(add.copy(note = "Новый текст", price = 333.0), db.recyclingDao().getProductOnce(add.id, 1))
        assertTrue(repo.receiveRecycling(id, 1, listOf(second.copy(count = 1850.0, countSuffix = Suffix.GRAM)), now))
        assertTrue(repo.getRecyclingList(1).first().single().products.all { it.isCompleted })
        assertEquals(Suffix.GRAM, db.addDao().getAllAddTableForExport().first().single { it.title == "Сыр" }.countSuffix)
    }

    @Test
    fun interruptedSnapshotSurvivesBackupWithoutReposting() = inMemory { db, repo ->
        val waiting = curd.copy(manualReceipt = true)
        val ready = curd.copy(title = "Сыр", count = 2.0)
        val partial = repo.insertRecycling(batch, listOf(waiting, ready), listOf(milk), now)
        val full = repo.insertRecycling(batch, listOf(waiting), listOf(milk), now)
        for (id in listOf(partial, full)) {
            assertEquals(1, repo.disposeRecycling(id, "Утиль").size)
            assertTrue(repo.disposeRecycling(id, "Утиль").isEmpty())
        }
        val snapshots = repo.getInterruptedRecycling(1).first()
        assertEquals(2, snapshots.size)
        assertTrue(snapshots.all { it.recycling.interruptedAt != null && it.ingredients.single().title == milk.title })
        assertEquals(2, snapshots.single { it.recycling.id == partial }.products.size)
        val batches = repo.getAllRecyclingForExport().first()
        val outputs = repo.getAllRecyclingProductsForExport().first()
        repo.clearAndInsertRecyclingForImport(batches, outputs)
        assertEquals(snapshots, repo.getInterruptedRecycling(1).first())
        assertTrue(repo.getInterruptedRecycling(2).first().isEmpty())
        assertEquals(ready.title, repo.getRecyclingList(1).first().single().products.single().title)
        assertEquals(1, db.addDao().getAllAddTableForExport().first().size)
        assertTrue(db.writeOffDao().getAllWriteOffTableForExport().first().all { it.recyclingId == null && !it.status })
    }

    @Test
    fun migrationPreservesLegacyProductAndCompletion() = runBlocking {
        val name = "recycling-receipt-migration-test"
        context.deleteDatabase(name)
        try {
            val old = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                old.seed()
                RecyclingRepositoryImpl(old.recyclingDao()).insertRecycling(batch,
                    listOf(curd.copy(count = 1.0, readyDay = 2, readyMonth = 12, readyYear = 2026)),
                    listOf(milk), now)
                // Воссоздаём v18 без новых полей, не требуя SQLite с DROP COLUMN.
                val sql = old.openHelper.writableDatabase
                sql.execSQL("CREATE TEMP TABLE saved AS SELECT * FROM recycling_product_table")
                sql.execSQL("DROP TABLE recycling_product_table")
                sql.execSQL("CREATE TEMP TABLE saved_batch AS SELECT * FROM recycling_table")
                sql.execSQL("DROP TABLE recycling_table")
                com.zaroslikov.data.room.database.migration.MIGRATION_16_17_SQL
                    .filter { it.startsWith("CREATE ") }.forEach(sql::execSQL)
                com.zaroslikov.data.room.database.migration.MIGRATION_17_18.migrate(sql)
                sql.execSQL("INSERT INTO recycling_table SELECT _id,day,month,year,note,idPT,start_hour,start_minute FROM saved_batch")
                sql.execSQL("INSERT INTO recycling_product_table SELECT _id,recycling_id,title,count,count_suffix,category," +
                    "ready_day,ready_month,ready_year,is_completed,add_id,idPT,ready_hour,ready_minute FROM saved")
                sql.version = 18
            } finally {
                old.close()
            }
            val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_18_19).build()
            try {
                val repo = RecyclingRepositoryImpl(upgraded.recyclingDao())
                val row = repo.getRecyclingList(1).first().single()
                assertNull(row.recycling.interruptedAt)
                val legacy = row.products.single()
                assertFalse(legacy.manualReceipt)
                assertFalse(legacy.useRelativeTime)
                assertNull(legacy.unitPrice)
                assertEquals(1, row.ingredients.size)
                repo.completeDueRecycling("2026-12-02T10:00")
                assertEquals("Творог", upgraded.addDao().getAllAddTableForExport().first().single().title)
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

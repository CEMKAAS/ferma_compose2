package com.zaroslikov.data.room

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.database.migration.MIGRATION_18_19
import com.zaroslikov.data.room.database.migration.MIGRATION_19_20
import com.zaroslikov.data.room.database.migration.MIGRATION_20_21
import com.zaroslikov.data.room.database.migration.MIGRATION_21_22
import com.zaroslikov.data.room.database.migration.MIGRATION_22_23
import com.zaroslikov.data.room.repository.RecyclingRepositoryImpl
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainRecyclingSummary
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
        // Проверяем схемы склада, кормов и общей версии без колонок ручной приёмки.
        for (version in 18..22) {
            migrateDatabase(version, seed = {
                if (version >= 19) MIGRATION_18_19.migrate(this)
                if (version >= 20) {
                    MIGRATION_19_20.migrate(this)
                    execSQL("INSERT INTO recycling_interruption_table VALUES(8,1,NULL,0)")
                }
                if (version >= 21) MIGRATION_20_21.migrate(this)
                if (version >= 22) MIGRATION_21_22.migrate(this)
                execSQL("INSERT INTO recycling_table(_id,day,month,year,note,idPT) VALUES(7,1,12,2026,'',1)")
                execSQL("""INSERT INTO recycling_product_table(recycling_id,title,count,count_suffix,
                    ready_day,ready_month,ready_year,is_completed,idPT) VALUES(7,'Творог',1,5,2,12,2026,0,1)""")
                execSQL("""INSERT INTO write_off_table(title,count,count_suffix,product_origin,
                    day,month,year,status,note,idPT,recycling_id) VALUES('Молоко',6,8,0,1,12,2026,1,'',1,7)""")
            }) { upgraded ->
                val repo = RecyclingRepositoryImpl(upgraded.recyclingDao())
                val row = repo.getRecyclingList(1).first().single()
                assertNull(row.recycling.interruptedAt)
                val legacy = row.products.single()
                assertFalse(legacy.manualReceipt)
                assertFalse(legacy.useRelativeTime)
                assertNull(legacy.unitPrice)
                assertEquals("Молоко", row.ingredients.single().title)
                val events = repo.getAllRecyclingInterruptionsForExport().first()
                assertEquals(if (version >= 20) listOf(8L) else emptyList(), events.map { it.id })
                repo.completeDueRecycling("2026-12-02T10:00")
                assertEquals("Творог", upgraded.addDao().getAllAddTableForExport().first().single().title)
            }
        }
    }

    @Test
    fun migrationFromRecycling19KeepsManualReceiptsAndCountsEachInterruptedBatchOnce() = runBlocking {
        migrateDatabase(19, seed = {
            // В версии 19 переработки были снимки прерываний, но ещё не было журнала склада.
            execSQL("ALTER TABLE recycling_product_table ADD COLUMN manual_receipt INTEGER NOT NULL DEFAULT 0")
            execSQL("ALTER TABLE recycling_product_table ADD COLUMN unit_price REAL")
            execSQL("ALTER TABLE recycling_product_table ADD COLUMN use_relative_time INTEGER NOT NULL DEFAULT 0")
            execSQL("ALTER TABLE recycling_table ADD COLUMN interrupted_at TEXT")
            execSQL("ALTER TABLE recycling_table ADD COLUMN interruption_json TEXT")
            execSQL("INSERT INTO recycling_table(_id,day,month,year,note,idPT) VALUES(1,1,12,2026,'',1)")
            execSQL("""INSERT INTO recycling_product_table(recycling_id,title,count,count_suffix,
                ready_day,ready_month,ready_year,is_completed,idPT,manual_receipt,unit_price,use_relative_time)
                VALUES(1,'Творог',1,5,2,12,2026,0,1,1,123.5,1)""")
            for (id in 2..3) {
                val snapshot = """{"products":[{"recyclingId":$id,"title":"Сыр","count":1.0,
                    "countSuffix":"KILOGRAM","idPT":1,"manualReceipt":true}],"ingredients":[]}"""
                execSQL("""INSERT INTO recycling_table(_id,day,month,year,note,idPT,interrupted_at,interruption_json)
                    VALUES($id,1,12,2026,'',1,'2026-12-01T10:00',?)""", arrayOf(snapshot))
            }
            // У частично прерванной партии остались два готовых товара, но одно прерывание.
            for (title in listOf("Сливки", "Масло")) {
                execSQL("""INSERT INTO add_table(title,count,day,month,year,price,count_suffix,price_suffix,note,idPT)
                    VALUES(?,1,1,12,2026,80,5,13,'',1)""", arrayOf(title))
                execSQL("""INSERT INTO recycling_product_table(recycling_id,title,count,count_suffix,is_completed,add_id,idPT)
                    VALUES(2,?,1,5,1,last_insert_rowid(),1)""", arrayOf(title))
            }
        }) { db ->
            val repo = RecyclingRepositoryImpl(db.recyclingDao())
            repo.completeDueRecycling("2026-12-03T10:00")
            val pending = repo.getAllRecyclingProductsForExport().first().single { it.recyclingId == 1L }
            assertTrue(pending.manualReceipt && pending.useRelativeTime)
            assertFalse(pending.isCompleted)
            assertEquals(123.5, requireNotNull(pending.unitPrice), 0.0)
            assertEquals(2, db.addDao().getAllAddTableForExport().first().size)
            val snapshots = repo.getInterruptedRecycling(1).first()
            assertEquals(setOf(2L, 3L), snapshots.map { it.recycling.id }.toSet())
            assertTrue(snapshots.all { it.products.single().title == "Сыр" })
            val events = repo.getAllRecyclingInterruptionsForExport().first()
            assertEquals(2, events.size)
            assertEquals(2L, events.single { it.endedCurrentCycle }.recyclingId)
            assertNull(events.single { !it.endedCurrentCycle }.recyclingId)
            assertEquals(DomainRecyclingSummary(1, 1, 0, 2), repo.observeSummary(1).first())
        }
    }

    private suspend fun migrateDatabase(
        version: Int,
        seed: SupportSQLiteDatabase.() -> Unit,
        verify: suspend (AppDatabase) -> Unit
    ) {
        val name = "recycling-receipt-$version-${System.nanoTime()}.db"
        try {
            val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val assets = InstrumentationRegistry.getInstrumentation().context.assets
                        assets.open("item_database_18.sql").bufferedReader().useLines { lines ->
                            lines.forEach(db::execSQL)
                        }
                        db.execSQL("INSERT INTO project_table(id,title,date,date_end,mode,archive) VALUES(1,'Ферма','','',1,0)")
                        seed(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                        error("Ожидалась новая тестовая база")
                }).build()
            FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }
            val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23)
                .build()
            try {
                val sql = upgraded.openHelper.writableDatabase
                assertEquals(23, sql.version)
                assertTrue(sql.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
                verify(upgraded)
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

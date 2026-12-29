package com.zaroslikov.data.room

import androidx.room.Room
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.database.migration.MIGRATION_20_21
import com.zaroslikov.data.room.database.migration.MIGRATION_21_22
import com.zaroslikov.data.room.database.migration.MIGRATION_22_23
import com.zaroslikov.data.room.mapper.table.exportFeed
import com.zaroslikov.data.room.mapper.table.restoreFeed
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedConsumptionTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.data.room.table.ferma.FeedPlanTable
import com.zaroslikov.data.room.table.ferma.FeedShareTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.FeedBackup
import com.zaroslikov.domain.repository.FeedSourceLocked
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

internal fun SupportSQLiteDatabase.dropFeedTables() {
    listOf("feed_share", "feed_consumption", "feed_plan", "feed_ingredient", "feed_batch").forEach {
        execSQL("DROP TABLE $it")
    }
}

@RunWith(AndroidJUnit4::class)
class FeedMigrationTest {
    @Test
    fun migrationFrom21KeepsFeedAndWarehouseLayout() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "feed-migration-21-${System.nanoTime()}.db"
        try {
            val original = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            val snapshot = try {
                original.projectDao().insertProject(ProjectTable(1, "Ферма", "2026-01-01", "", true, false, null, null))
                original.feedDao().insert(
                    FeedBatchTable(0, 1, "Овёс", 5.0, Suffix.KILOGRAM, 50.0, Suffix.RUBLE, "2026-12-19T10:00")
                )
                val feed = original.feedDao().exportFeed()
                assertEquals("Овёс", feed.batches.single().name)
                original.openHelper.writableDatabase.apply {
                    execSQL("INSERT INTO settings_table VALUES (1,13,5,8,12,1,'[]')")
                    execSQL("DROP TABLE farm_operation_table")
                    version = 21
                }
                feed
            } finally {
                original.close()
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file)
                .addMigrations(MIGRATION_21_22, MIGRATION_22_23).build()
            try {
                assertEquals(snapshot, db.feedDao().exportFeed())
                val sql = db.openHelper.writableDatabase
                assertEquals(23, sql.version)
                sql.query("SELECT warehouse_card_codes FROM settings_table WHERE idPT=1").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("[]", it.getString(0))
                }
                assertTrue(sql.query("SELECT * FROM farm_operation_table").use { !it.moveToFirst() })
                assertTrue(sql.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
    }

    @Test
    fun schemaMigrationBackupAndCascade() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "feed-migration-${System.nanoTime()}.db"
        val project = ProjectTable(1, "Ферма", "2026-01-01", "", true, false, null, null)
        try {
            val original = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                original.projectDao().insertProject(project)
                original.openHelper.writableDatabase.apply {
                    execSQL("DROP TABLE farm_operation_table")
                    dropFeedTables()
                    version = 20
                }
            } finally {
                original.close()
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file)
                .addMigrations(MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23).build()
            try {
                val dao = db.feedDao()
                assertEquals(FeedBackup(), dao.exportFeed())
                val date = "2026-12-19T10:00"
                val batch = dao.insert(FeedBatchTable(0, 1, "Овёс", 5.0, Suffix.KILOGRAM, 50.0, Suffix.RUBLE, date))
                dao.insert(FeedIngredientTable(0, batch, 17, 2, "Овёс", ProductOrigin.EXPENSES,
                    Suffix.KILOGRAM, 5.0, 5.0, 50.0, 0.0))
                dao.insert(FeedIngredientTable(0, batch, 18, 8, "Сено", ProductOrigin.ADD,
                    Suffix.KILOGRAM, 1.0, 1.0, 0.0, 0.0))
                assertTrue(!db.addDao().isFeedLinked(2))
                assertTrue(!db.expensesDao().isFeedLinked(8))
                assertTrue(runCatching { db.expensesDao().deleteExpensesById(2) }.exceptionOrNull() is FeedSourceLocked)
                assertTrue(runCatching { db.addDao().deleteAddById(8) }.exceptionOrNull() is FeedSourceLocked)
                assertTrue(runCatching { db.writeOffDao().deleteWriteOff(17) }.exceptionOrNull() is FeedSourceLocked)
                assertTrue(runCatching { db.recyclingDao().deleteProduct(8, 1) }.exceptionOrNull() is FeedSourceLocked)
                dao.savePlan(FeedPlanTable(batch, """{"portions":[]}""", date, null))
                assertEquals(date, dao.nextTime())
                assertEquals(1, dao.due(date).size)
                val event = FeedConsumptionTable(0, batch, "token", date, date, 1.0, 10.0, false)
                val consumption = dao.insert(event)
                dao.insert(FeedShareTable(consumption, 7, "Зорька", 1, 1.0, 10.0, 10.0))
                val snapshot = dao.exportFeed()
                db.withTransaction { dao.restoreFeed(snapshot) }
                assertEquals(snapshot, dao.exportFeed())
                assertTrue(runCatching { dao.insert(event) }.isFailure)
                assertEquals(1, dao.shares(1).size)
                assertTrue(dao.shares(2).isEmpty())
                db.projectDao().deleteProject(project)
                assertEquals(FeedBackup(), dao.exportFeed())
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
    }
}

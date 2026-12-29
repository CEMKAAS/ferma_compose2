package com.zaroslikov.data.room

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.ExpensesRepositoryImpl
import com.zaroslikov.data.room.repository.FeedRepositoryImpl
import com.zaroslikov.data.room.repository.RecyclingRepositoryImpl
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainRecyclingSummary
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedSourceLocked
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecyclingFeedIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var feed: FeedRepositoryImpl
    private lateinit var recycling: RecyclingRepositoryImpl
    private val kg = Suffix.KILOGRAM
    private val now = "2026-12-01T10:00"
    private val batch = DomainRecycling(day = 1, month = 12, year = 2026, idPT = 1)
    private val flour = DomainRecyclingProduct(
        title = "Мука", count = 0.0, countSuffix = kg, idPT = 1, manualReceipt = true
    )
    private val grain = DomainWriteOffTable(
        title = "Зерно", count = 2.0, countSuffix = kg, productOrigin = ProductOrigin.EXPENSES,
        day = 1, month = 12, year = 2026, status = true, note = "", idPT = 1
    )

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        feed = FeedRepositoryImpl(db)
        recycling = RecyclingRepositoryImpl(db.recyclingDao())
        runBlocking {
            db.projectDao().insertProject(ProjectTable(
                id = 1, title = "Ферма", date = "", dateEnd = "", mode = true, archive = false,
                imagePath = null, currentIcon = null
            ))
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(
                DomainExpensesTable(title = grain.title, count = 10.0, countSuffix = kg, price = 100.0,
                    day = 1, month = 12, year = 2026, category = null, idPT = 1)
            )
        }
    }

    @After
    fun close() = db.close()

    @Test
    fun wizardUsesOnlyFreeStockBeforeAndAfterFeedWriteOff() = runBlocking {
        db.addDao().insert(AddTable(
            title = "Овёс", count = 10.0, countSuffix = kg, price = 0.0, priceSuffix = Suffix.RUBLE,
            day = 1, month = 12, year = 2026, category = null, animalId = null, note = "", idPT = 1
        ))
        val oats = grain.copy(title = "Овёс", productOrigin = ProductOrigin.ADD)
        val feedId = feed.prepare(1, "Смесь", listOf(
            FeedInput(FeedKey(oats.title, ProductOrigin.ADD, kg), 8.0),
            FeedInput(FeedKey(grain.title, ProductOrigin.EXPENSES, kg), 8.0)
        ), Suffix.RUBLE)
        suspend fun create(vararg raw: DomainWriteOffTable) =
            recycling.insertRecyclingFromStock(batch, listOf(flour), raw.toList(), now)

        assertEquals(0L, create(grain, oats.copy(count = 2001.0, countSuffix = Suffix.GRAM)))
        assertEquals(0L, create(oats, grain.copy(count = 2.001)))
        assertTrue(recycling.getAllRecyclingForExport().first().isEmpty())
        assertTrue(create(grain.copy(count = 1.0), oats.copy(count = 1.0)) > 0)
        feed.dispose(1, feedId, 16.0)
        assertTrue(create(grain.copy(count = 1000.0, countSuffix = Suffix.GRAM), oats.copy(count = 1.0)) > 0)
        assertEquals(0L, create(grain.copy(count = 0.001)))
        assertEquals(0L, create(oats.copy(count = 0.001)))
        assertEquals(2, recycling.getRecyclingList(1).first().size)
    }

    @Test
    fun manualReceiptUsedForFeedSurvivesInterruptionAndRejectsPriceChanges() = runBlocking {
        val id = recycling.insertRecyclingFromStock(
            batch, listOf(flour, flour.copy(title = "Отруби")), listOf(grain), now
        )
        val planned = recycling.getRecyclingList(1).first().single().products.single { it.title == flour.title }
        assertTrue(recycling.receiveRecycling(id, 1, listOf(planned.copy(count = 1.5, unitPrice = 30.0)), now))
        val source = recycling.getRecyclingSources(1).first().single()
        feed.prepare(1, "Рацион", listOf(FeedInput(FeedKey(flour.title, ProductOrigin.ADD, kg), 1.0)), Suffix.RUBLE)
        val failure = runCatching { recycling.updateRecyclingPrices(id, 1, mapOf(planned.id to 50.0)) }.exceptionOrNull()
        assertTrue(failure is FeedSourceLocked)

        assertEquals(1, recycling.disposeRecycling(id, "Утиль").size)
        assertTrue(recycling.disposeRecycling(id, "Утиль").isEmpty())
        assertEquals(source, recycling.getRecyclingSources(1).first().single())
        assertTrue(db.recyclingDao().isFeedLinked(source.id))
        val snapshot = recycling.getInterruptedRecycling(1).first().single()
        assertEquals(30.0, checkNotNull(snapshot.products.single { it.isCompleted }.unitPrice), 0.0)
        assertEquals(DomainRecyclingSummary(interruptedBatches = 1), recycling.observeSummary(1).first())
    }
}

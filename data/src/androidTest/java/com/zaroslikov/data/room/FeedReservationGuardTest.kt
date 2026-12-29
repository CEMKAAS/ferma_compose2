package com.zaroslikov.data.room

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.ExpensesRepositoryImpl
import com.zaroslikov.data.room.repository.FeedRepositoryImpl
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.RecyclingProductTable
import com.zaroslikov.data.room.table.ferma.RecyclingTable
import com.zaroslikov.data.room.table.ferma.SaleTable
import com.zaroslikov.data.room.table.ferma.WriteOffTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedStockReserved
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedReservationGuardTest {
    private lateinit var db: AppDatabase
    private lateinit var feed: FeedRepositoryImpl
    private val kg = Suffix.KILOGRAM
    private val rub = Suffix.RUBLE
    private val bought = ProductOrigin.EXPENSES
    private val name = "Овёс"
    private val recycling = RecyclingTable(day = 1, month = 12, year = 2026, note = "Помол", idPT = 1)
    private val flour = RecyclingProductTable(
        recyclingId = 0, title = "Мука", count = 1.0, countSuffix = kg, category = null,
        readyDay = null, readyMonth = null, readyYear = null, isCompleted = false, addId = null, idPT = 1
    )

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        feed = FeedRepositoryImpl(db)
        runBlocking {
            for (project in 1L..2L) db.projectDao().insertProject(
                ProjectTable(id = project, title = "Ферма $project", date = "", dateEnd = "", mode = true,
                    archive = false, imagePath = null, currentIcon = null)
            )
        }
    }

    @After
    fun close() = db.close()

    private suspend fun reserve(): Long {
        val source = ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(
            DomainExpensesTable(title = name, count = 10.0, countSuffix = kg, price = 100.0,
                day = 1, month = 12, year = 2026, category = null, idPT = 1)
        )
        return feed.prepare(1, "Рацион", listOf(FeedInput(FeedKey(name, bought, kg, source), 8.0)), rub)
    }

    private fun sale(amount: Double) = SaleTable(
        title = name, count = amount, countSuffix = kg, price = 10.0, priceAll = null,
        priceSuffix = rub, day = 1, month = 12, year = 2026, category = null,
        productOrigin = bought, buyer = null, note = "", idPT = 1
    )

    private fun raw(amount: Double) = WriteOffTable(
        title = name, count = amount, countSuffix = kg, price = null, priceAll = null,
        priceSuffix = rub, category = null, productOrigin = bought, day = 1, month = 12,
        year = 2026, status = false, note = "", idPT = 1
    )

    private suspend fun blocked(action: suspend () -> Unit) {
        val failure = runCatching { action() }.exceptionOrNull()
        assertTrue("Expected FeedStockReserved, got $failure", failure is FeedStockReserved)
    }

    @Test
    fun saleMayUseOnlyFreeStockAndEditingCreditsItsOwnQuantity() = runBlocking {
        reserve()
        val sales = db.saleDao()
        blocked { sales.insertSale(sale(2.001)) }
        assertTrue(sales.getAllSaleItems(1).first().isEmpty())
        sales.insertSale(sale(1.0))
        val original = sales.getAllSaleItems(1).first().single()
        val limit = original.copy(count = 2000.0, countSuffix = Suffix.GRAM)
        sales.updateSale(limit)
        blocked { sales.updateSale(limit.copy(count = 2001.0, note = "Изменено")) }
        blocked { db.writeOffDao().insertWriteOff(raw(0.001)) }
        assertEquals(listOf(limit), sales.getAllSaleItems(1).first())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
    }

    @Test
    fun ownProductionReserveProtectsWriteOffsAndPreviouslyRecordedSales() = runBlocking {
        db.addDao().insert(AddTable(title = name, count = 10.0, day = 1, month = 12, year = 2026,
            price = 0.0, countSuffix = kg, priceSuffix = rub, category = null, animalId = null,
            note = "", idPT = 1))
        val own = ProductOrigin.ADD
        db.saleDao().insertSale(sale(0.5).copy(productOrigin = own))
        feed.prepare(1, "Рацион", listOf(FeedInput(FeedKey(name, own, kg), 8.0)), rub)
        val writes = db.writeOffDao()
        val movement = raw(1500.0).copy(productOrigin = own, countSuffix = Suffix.GRAM)
        blocked { writes.insertWriteOff(movement.copy(count = 1501.0)) }
        writes.insertWriteOff(movement)
        val saved = writes.getAllWriteOffItems(1).first().single()
        val updated = saved.copy(count = 1.5, countSuffix = kg, status = true)
        writes.updateWriteOff(updated)
        blocked { writes.updateWriteOff(updated.copy(count = 1.501, status = false)) }
        blocked { db.saleDao().insertSale(sale(0.01).copy(productOrigin = own)) }
        assertEquals(listOf(updated), writes.getAllWriteOffItems(1).first())
        assertEquals(0.5, db.saleDao().getAllSaleItems(1).first().single().count, 0.0)
    }

    @Test
    fun recyclingAggregatesMixedUnitsAndRollsBackEveryRowOnFailure() = runBlocking {
        reserve()
        val dao = db.recyclingDao()
        val products = listOf(flour to true)
        val exact = listOf(raw(1.0), raw(1000.0).copy(countSuffix = Suffix.GRAM))
        val excess = listOf(raw(1.0).copy(title = "Рожь")) + exact + raw(0.001)
        blocked { dao.insertRecycling(recycling, products, excess) }
        assertTrue(dao.getAllRecyclingForExport().first().isEmpty())
        assertTrue(dao.getAllRecyclingProductsForExport().first().isEmpty())
        assertTrue(db.addDao().getAllAddTableForExport().first().isEmpty())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())

        val id = dao.insertRecycling(recycling, products, listOf(raw(1.0)))
        val batch = recycling.copy(id = id)
        val product = dao.getRecyclingProducts(id).single()
        dao.updateRecycling(batch, listOf(product to true), exact)
        val before = db.writeOffDao().getAllWriteOffItems(1).first()
        assertEquals(2, before.size)
        val output = db.addDao().getAllAddTableForExport().first().single()
        blocked {
            dao.updateRecycling(batch.copy(note = "Изменено"),
                listOf(product.copy(count = 2.0) to true), excess)
        }
        assertEquals(listOf(batch), dao.getAllRecyclingForExport().first())
        assertEquals(listOf(product), dao.getRecyclingProducts(id))
        assertEquals(before, db.writeOffDao().getAllWriteOffItems(1).first())
        assertEquals(listOf(output), db.addDao().getAllAddTableForExport().first())
    }

    @Test
    fun guardIsScopedToActiveReservationProjectOriginTitleAndCompatibleUnit() = runBlocking {
        val id = reserve()
        val sales = db.saleDao()
        sales.insertSale(sale(20.0).copy(idPT = 2))
        sales.insertSale(sale(20.0).copy(title = "Рожь"))
        sales.insertSale(sale(20.0).copy(productOrigin = ProductOrigin.ADD))
        sales.insertSale(sale(20.0).copy(countSuffix = Suffix.PIECES))
        assertEquals(1, sales.getAllSaleItems(2).first().size)
        assertEquals(3, sales.getAllSaleItems(1).first().size)
        blocked { sales.insertSale(sale(3.0)) }
        feed.dispose(1, id, 8.0)
        sales.insertSale(sale(3.0))
        assertEquals(4, sales.getAllSaleItems(1).first().size)
        assertEquals(-1.0, db.warehouseDao().getCurrentExpensesProductList(name, 1)
            .first().filter { it.suffix == kg }.sumOf { it.count }, 0.0)
    }
}

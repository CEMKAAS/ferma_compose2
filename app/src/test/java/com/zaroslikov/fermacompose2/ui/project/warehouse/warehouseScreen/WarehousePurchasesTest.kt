package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent
import com.zaroslikov.domain.repository.FeedIngredient
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedLot
import com.zaroslikov.domain.repository.FeedState
import com.zaroslikov.domain.repository.FeedStock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehousePurchasesTest {
    private val kg = Suffix.KILOGRAM
    private val rub = Suffix.RUBLE
    private val settings = DomainSettings()
    private val receipt = DomainExpensesTable(
        id = 1, title = "Овёс", count = 6.0, countSuffix = kg, price = 120.0,
        day = 15, month = 12, year = 2026, category = null
    )
    private val key = FeedKey("Овёс", ProductOrigin.EXPENSES, kg, 1)
    private val batch = FeedBatch(
        1, "Смесь", 5.0, kg, 80.0, rub, "2026-12-15", null,
        listOf(
            FeedIngredient(FeedInput(key.copy(sourceId = 3), 4.0), 4.0, 80.0),
            FeedIngredient(FeedInput(FeedKey("Овёс", ProductOrigin.ADD, Suffix.GRAM), 1000.0), 1.0, 0.0)
        ), null, null, null, emptyList()
    )

    @Test
    fun sameTitleReceiptsKeepFreeLotPricesAndSeparateReservation() {
        val purchases = listOf(
            receipt, receipt.copy(id = 2, price = 180.0, day = 16),
            receipt.copy(id = 3, count = 4.0, price = 20.0, priceAll = 80.0),
            receipt.copy(id = 4, animalId = 7), receipt.copy(id = 5, isFood = true)
        )
        val feed = FeedState(listOf(batch), listOf(
            FeedStock(key, 5.0, listOf(FeedLot(1, 5.0, 100.0, 0.0, rub))),
            FeedStock(key.copy(sourceId = 2), 6.0, listOf(FeedLot(2, 6.0, 180.0, 0.0, rub)))
        ))
        val rows = calculateWarehousePurchases(purchases, feed, emptyList(), settings)
        assertEquals(3, rows.size)
        assertEquals(11.0, rows.sumOf { it.count }, 0.0)
        assertEquals(listOf(2L, 1L, 3L), rows.map { it.receipt?.id })
        assertEquals(listOf(180.0, 100.0, 80.0), rows.map { it.receipt?.cost })
        assertNull(rows[1].receipt?.feedLink)
        assertEquals(PurchaseFeedLink.RESERVED, rows.last().receipt?.feedLink)
        assertEquals(4.0, rows.last().reserved, 0.0)
        assertTrue(rows.last().visibleByDefault)
    }

    @Test
    fun closureKeepsReceiptLockedAndRemovesReservationWithoutHidingOtherNegativeStock() {
        val closed = batch.copy(events = listOf(FeedEvent("2026-12-16", null, 5.0, 80.0, true, emptyList())))
        val negative = WarehouseItem("Овёс", -1.0, kg, CountOfWarehouse.Minus)
        val rows = calculateWarehousePurchases(
            listOf(receipt.copy(id = 3, count = 4.0, price = 80.0)),
            FeedState(listOf(closed)), listOf(negative), settings
        )
        assertEquals(PurchaseFeedLink.CLOSED, rows.first().receipt?.feedLink)
        assertEquals(0.0, rows.first().reserved, 0.0)
        assertFalse(rows.first().visibleByDefault)
        assertEquals(negative, rows.last())
        val production = listOf(WarehouseItem("Овёс", 0.0, kg, CountOfWarehouse.Zero))
        val active = production.withProductionReservations(listOf(batch), settings).single()
        assertEquals(1.0, active.reserved, 0.0)
        assertTrue(active.visibleByDefault)
        assertEquals(production, production.withProductionReservations(listOf(closed), settings))
    }
}

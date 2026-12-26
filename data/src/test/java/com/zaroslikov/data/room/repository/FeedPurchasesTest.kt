package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class FeedPurchasesTest {
    private val purchase = ExpensesTable(
        id = 19, title = "Зерно", count = 3.0, day = 15, month = 12, year = 2026,
        price = 10.0, priceAll = null, countSuffix = Suffix.KILOGRAM, priceSuffix = Suffix.RUBLE,
        category = "Зерновые", note = "Склад", isFood = false, isShowFood = false, feedFood = null,
        feedFoodSuffix = null, countAnimal = null, foodDesignedDay = null, lastDayFood = null,
        weight = null, weightSuffix = null, idPT = 1
    )
    private val part = FeedIngredientTable(
        batchId = 1, writeOffId = null, sourceId = purchase.id, title = purchase.title,
        origin = ProductOrigin.EXPENSES, suffix = Suffix.GRAM, amount = 1000.0, quantity = 1.0,
        cost = 3.33, allocated = 0.0
    )

    @Test fun customTotalKeepsRemainderAndOriginalReceiptOrder() {
        val (free, reserved) = checkNotNull(purchase.splitForFeed(listOf(part)))
        assertEquals(purchase.copy(count = 2.0, price = 6.67), free)
        assertEquals(purchase.copy(id = 0, count = 1.0, price = 3.33), reserved)
        assertNull(reserved.splitForFeed(listOf(part)))
    }

    @Test fun unitPriceIsPreservedAcrossMultipleHistoricalReservations() {
        val receipt = purchase.copy(price = 3.5, priceAll = 10.5)
        val input = part.copy(cost = 3.5)
        val (free, reserved) = checkNotNull(receipt.splitForFeed(listOf(input, input.copy(batchId = 2))))
        assertEquals(receipt.copy(count = 1.0, priceAll = 3.5), free)
        assertEquals(receipt.copy(id = 0, count = 2.0, priceAll = 7.0), reserved)
    }
}

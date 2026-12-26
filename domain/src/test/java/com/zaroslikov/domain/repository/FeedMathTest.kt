package com.zaroslikov.domain.repository


import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class FeedMathTest {
    private val grain = FeedKey("Зерно", ProductOrigin.EXPENSES, Suffix.KILOGRAM)
    private val own = FeedKey("Овёс", ProductOrigin.ADD, Suffix.GRAM)
    private val rub = Suffix.RUBLE
    private val stock = listOf(
        FeedStock(grain, 7.0, listOf(FeedLot(1, 2.0, 40.0, 20.0, rub), FeedLot(2, 5.0, 150.0, 0.0, rub))),
        FeedStock(own, 500.0, listOf(FeedLot(1, 500.0, 0.0, 0.0, null)))
    )

    @Test fun fifoAndUnits() {
        val batch = FeedMath.recipe(stock, listOf(FeedInput(grain, 4.0), FeedInput(own, 500.0)), rub)
        assertEquals(4.5, batch.quantity, 0.0)
        assertEquals(100.0, batch.cost, 0.0)
        assertEquals(20.0, batch.parts.sumOf { it.allocated }, 0.0)
        assertEquals(listOf(2.0, 2.0, 500.0), batch.parts.map { it.amount })
    }

    @Test fun receiptSelectionUsesOnlyThatPurchasesPriceAndBalance() {
        val receipts = stock.first().lots.map {
            FeedStock(grain.copy(sourceId = it.id), it.amount, listOf(it))
        }
        val first = receipts.first().key
        val second = receipts.last().key
        val selected = FeedMath.recipe(receipts, listOf(FeedInput(second, 2.0)), rub)
        assertEquals(60.0, selected.cost, 0.0)
        assertEquals(2L, selected.parts.single().sourceId)
        val mixed = FeedMath.recipe(receipts, listOf(FeedInput(first, 1.0), FeedInput(second, 2.0)), rub)
        assertEquals(80.0, mixed.cost, 0.0)
        assertEquals(10.0, mixed.parts.sumOf { it.allocated }, 0.0)
        for (invalid in listOf(FeedInput(grain, 1.0), FeedInput(first, 3.0), FeedInput(grain.copy(sourceId = 3), 1.0))) {
            assertThrows(IllegalArgumentException::class.java) { FeedMath.recipe(receipts, listOf(invalid), rub) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            FeedMath.recipe(receipts.take(1), listOf(FeedInput(grain, 1.0), FeedInput(first, 1.0)), rub)
        }
    }

    @Test fun rejectsOverdraftAndDuplicateInput() {
        for (request in listOf(listOf(FeedInput(grain, 7.1)), List(2) { FeedInput(grain, 5.0) },
            listOf(FeedInput(grain, Double.NaN)), listOf(FeedInput(grain, 0.0)), emptyList())) {
            assertThrows(IllegalArgumentException::class.java) { FeedMath.recipe(stock, request, rub) }
        }
    }

    @Test fun scheduleBoundariesAndIntervals() {
        val plan = FeedPlan(listOf(FeedPortion(1, 2.0)), true, start = "2026-12-01",
            end = "2026-12-05", everyDays = 2,
            slots = listOf(FeedSlot("18:00", 3.0), FeedSlot("08:00", 2.0)))
        val now = LocalDateTime.parse("2026-12-01T18:00")
        assertEquals("2026-12-03T08:00", FeedMath.next(plan, now).toString())
        assertEquals("2026-12-04T08:00", FeedMath.next(plan.copy(weekdays = setOf(5)), now).toString())
        assertNull(FeedMath.next(plan, now.plusDays(4)))
        assertNull(FeedMath.next(plan.copy(paused = true), now))
        assertNull(FeedMath.next(plan.copy(automatic = false), now))
    }

    @Test fun fractionalCostReconcilesToLastCent() {
        val portions = List(3) { FeedPortion(it.toLong(), 1.0) }
        val split = FeedMath.split(10.0, portions, 2)
        assertEquals(listOf(3.33, 3.34, 3.33), split)
        assertEquals(10.0, split.sum(), 1e-10)
    }
}

package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.domain.models.DomainAddTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.*
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedPart
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class ProcessingTest {
    @Test fun feedHoldsTheSelectedLotBeforeFifoAcrossUnitsAndOrigins() {
        val own = DomainAddTable(
            id = 1, title = "Зерно", count = 2.0, countSuffix = Suffix.KILOGRAM, price = 20.0,
            day = 1, month = 12, year = 2026, category = null, note = "", idPT = 1
        )
        val bought = DomainExpensesTable(
            id = 1, title = "Зерно", count = 2.0, countSuffix = Suffix.KILOGRAM, price = 80.0,
            day = 1, month = 12, year = 2026, category = null, idPT = 1
        )
        fun balance(count: Double) = listOf(DomainTitleCountSuffix("Зерно", count, Suffix.KILOGRAM))
        val stock = processingStock(
            balance(2.5), balance(2.0),
            listOf(own, own.copy(id = 2, day = 2, price = 60.0)),
            listOf(bought, bought.copy(id = 2, day = 2, price = 200.0)),
            DomainSettings(),
            listOf(
                FeedPart(FeedKey("Зерно", ProductOrigin.ADD, Suffix.GRAM), 2, 1000.0, 1.0, 0.0, 0.0),
                FeedPart(FeedKey("Зерно", ProductOrigin.EXPENSES, Suffix.KILOGRAM), 2, 2.0, 2.0, 200.0, 0.0)
            )
        )
        // Из первой партии уже продано 0,5 кг, вторая наполовину отложена на корм.
        val production = stock.single { it.origin == ProductOrigin.ADD }
        assertEquals(2.5, production.count, 1e-8)
        assertEquals(30.0, production.priceFor(2.0)!!, 1e-8)
        val purchase = stock.single { it.origin == ProductOrigin.EXPENSES }
        assertEquals(40.0, purchase.unitPrice!!, 1e-8)
        assertEquals("Добавлено 01.12.2026", purchase.purchaseDateLabel)
    }

    @Test fun purchaseDateTracksTheNewestRemainingLotWithoutChangingFifo() {
        val older = DomainExpensesTable(title = "Сахар", count = 1.0, countSuffix = Suffix.KILOGRAM,
            day = 30, month = 12, year = 2025, id = 2, price = 10.0, category = null)
        val newest = older.copy(day = 3, month = 1, year = 2026, id = 1, price = 50.0)
        fun remaining(count: Double, vararg lots: DomainExpensesTable) = processingStock(
            emptyList(), listOf(DomainTitleCountSuffix("Сахар", count, Suffix.KILOGRAM)),
            emptyList(), lots.toList(), DomainSettings()
        ).single()
        val mixed = remaining(2.0, older, newest)
        assertEquals("Последняя покупка 03.01.2026", mixed.purchaseDateLabel)
        assertEquals(10.0, mixed.priceFor(1.0)!!, 1e-8)
        assertEquals("Добавлено 03.01.2026", remaining(1.0, older, newest).purchaseDateLabel)
        assertNull(remaining(1.0).purchaseDateLabel)
        assertNull(remaining(1.0, newest.copy(month = 2, day = 30)).purchaseDateLabel)
        assertNull(mixed.copy(origin = ProductOrigin.ADD).purchaseDateLabel)
    }

    @Test fun consecutiveIssuesConserveTheCostOfBothPurchases() {
        val lot = DomainExpensesTable(title = "Сахар", count = 1.0, countSuffix = Suffix.KILOGRAM,
            id = 1, price = 10.0, category = null)
        fun remaining(count: Double) = processingStock(emptyList(), listOf(
            DomainTitleCountSuffix("Сахар", count, Suffix.KILOGRAM)
        ), emptyList(), listOf(lot, lot.copy(id = 2, price = 50.0)), DomainSettings()).single()
        assertEquals(30.0, remaining(2.0).unitPrice!!, 1e-8)
        assertEquals(10.0, remaining(2.0).priceFor(1.0)!!, 1e-8)
        assertEquals(50.0, remaining(1.0).priceFor(1.0)!!, 1e-8)
        assertEquals(30.0, remaining(1.5).priceFor(1.0)!!, 1e-8)
    }

    @Test fun stockKeepsOriginAndDimensionAndValuesRemainingPurchases() {
        val own = listOf(DomainTitleCountSuffix("Сахар", 1.0, Suffix.KILOGRAM))
        val purchases = listOf(
            DomainTitleCountSuffix("Сахар", 2.0, Suffix.KILOGRAM),
            DomainTitleCountSuffix("Сахар", -500.0, Suffix.GRAM),
            DomainTitleCountSuffix("Сахар", 1.0, Suffix.PIECES),
            DomainTitleCountSuffix("Соль", -1.0, Suffix.GRAM)
        )
        val lots = listOf(DomainExpensesTable(
            title = "Сахар", count = 2.0, countSuffix = Suffix.KILOGRAM, category = null,
            price = 72.0, priceAll = 144.0
        ))
        val rows = processingStock(own, purchases, emptyList(), lots, DomainSettings())
        assertEquals(3, rows.map { it.key }.distinct().size)
        val bought = rows.single { it.origin == ProductOrigin.EXPENSES && it.suffix == Suffix.KILOGRAM }
        assertEquals(1.5, bought.count, 1e-8)
        assertEquals(72.0, bought.unitPrice!!, 1e-8)
        assertNull(rows.single { it.origin == ProductOrigin.ADD }.unitPrice)
    }

    @Test fun quantityAndPricesFollowActualUnit() {
        assertEquals(0.95, "0,95".processingValue()!!, 1e-8)
        listOf("-1", "1e10", "0.5.8", "NaN", "Infinity", "").forEach { assertNull(it.processingValue()) }
        assertEquals("1,2", 1.20.processingNumber())
        assertEquals(0.4, convertUnitPrice(400.0, Suffix.KILOGRAM, Suffix.GRAM)!!, 1e-8)
        assertNull(convertUnitPrice(400.0, Suffix.LITERS, Suffix.GRAM))
    }

    @Test fun finalSecondsStillCountAsOneMinute() {
        val made = DomainRecycling(1, 25, 12, 2026, 9, 0, idPT = 1)
        val product = DomainRecyclingProduct(
            title = "Сыр", count = 0.0, countSuffix = Suffix.NO, readyYear = 2026, readyMonth = 12,
            readyDay = 25, readyHour = 10, readyMinute = 0, idPT = 1, manualReceipt = true
        )
        val item = DomainRecyclingWithProducts(made, listOf(product), emptyList())
            .toRecyclingItem(LocalDateTime.of(2026,12,25,9,59,45))
        assertEquals(1L, item.products.single().minutesLeft)
        assertTrue(item.batchProgress() < 1f)
    }
}

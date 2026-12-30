package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.models.table.DomainSettings
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class RecyclingWizardTest {
    private val start = LocalDateTime.of(2026, 12, 31, 22, 30)
    private val milk = ProcessingStock("Молоко", Suffix.LITERS, ProductOrigin.ADD, 18.0, 60.0)
    private val purchase = milk.copy(origin = ProductOrigin.EXPENSES, count = 4.0, unitPrice = 80.0)
    private val curd = WizardOutput(title = "Творог", delayed = true, hours = "8")
    private val draft = WizardDraft(start, mapOf(milk.key to "6"), listOf(curd))

    @Test fun knownOutputsAreSummedEvenIfOtherPricesAreMissing() {
        val cheese = WizardOutput(title = "Сыр", count = "1", unit = Suffix.KILOGRAM)
        val whey = WizardOutput(title = "Сыворотка", count = "4,5", unit = Suffix.LITERS, price = "40")
        val subtotal = knownOutputTotal(listOf(cheese.amount, whey.amount, curd.amount))
        assertEquals(180.0, subtotal!!, 0.0)
        assertEquals(415.0, 595.0 - subtotal, 0.0)
        assertEquals(630.0, knownOutputTotal(listOf(whey.amount, cheese.copy(price = "450").amount))!!, 0.0)
    }

    @Test fun missingAndExplicitlyZeroPricesAreDifferent() {
        assertNull(knownOutputTotal(emptyList()))
        assertNull(knownOutputTotal(listOf(null, null)))
        assertEquals(0.0, knownOutputTotal(listOf(null, 0.0))!!, 0.0)
        val form = draft.copy(raw = mapOf(milk.key to "6", purchase.key to "1,5"))
        val stock = listOf(milk, purchase.copy(unitPrice = null))
        assertNull(form.ingredients(stock, Suffix.RUBLE).rawCost())
        val priced = form.copy(estimates = mapOf(purchase.key to RawEstimate("80", "120")))
        assertEquals(480.0, priced.ingredients(stock, Suffix.RUBLE).rawCost()!!, 0.0)
    }

    @Test fun delayedUnknownYieldWaitsForReceiptAcrossYearBoundary() {
        val result = curd.product(start)
        assertTrue(result.manualReceipt)
        assertTrue(result.useRelativeTime)
        assertEquals(0.0, result.count, 0.0)
        assertEquals(Suffix.NO, result.countSuffix)
        assertEquals(start.plusHours(8), result.readyDateTime())
        assertNull(result.unitPrice)
        assertTrue(draft.validFor(5, listOf(milk), start))
    }

    @Test fun immediateOutputRequiresQuantityAndUnit() {
        val output = curd.copy(delayed = false)
        assertNotNull(output.error(start, emptySet()))
        assertNotNull(output.copy(count = "1").error(start, emptySet()))
        val ready = output.copy(count = "1,25", unit = Suffix.KILOGRAM, price = "150")
        assertNull(ready.error(start, emptySet()))
        assertFalse(ready.product(start).manualReceipt)
        assertNull(ready.product(start).readyYear)
        assertEquals(187.5, ready.amount!!, 0.0)
        assertEquals(150.0, ready.product(start).unitPrice!!, 0.0)
    }

    @Test fun invalidDurationAndRawNameCannotPassReview() {
        for (invalid in listOf(
            curd.copy(hours = "0", minutes = "0"), curd.copy(minutes = "60"),
            curd.copy(relative = false, deadline = start), curd.copy(title = " молоко "),
            curd.copy(count = "0", unit = Suffix.GRAM)
        )) assertFalse(draft.copy(outputs = listOf(invalid)).validFor(5, listOf(milk), start))
    }

    @Test fun stockIsRecheckedAndOriginsAreNotMerged() {
        val form = draft.copy(raw = mapOf(milk.key to "6", purchase.key to "1,5"))
        val stock = listOf(milk, purchase)
        assertTrue(form.validFor(5, stock, start))
        val ingredients = form.ingredients(stock, Suffix.RUBLE)
        assertEquals(listOf(360.0, 120.0), ingredients.map { it.priceAll })
        assertEquals(listOf(ProductOrigin.ADD, ProductOrigin.EXPENSES), ingredients.map { it.productOrigin })
        assertFalse(form.validFor(5, stock.drop(1), start))
        assertFalse(form.validFor(5, listOf(milk, purchase.copy(count = 1.0)), start))
    }

    @Test fun changingQuantityRecalculatesCostAndChangingUnitsClearsPrice() {
        val output = curd.copy(count = "2", unit = Suffix.KILOGRAM, price = "50", total = "100")
        assertEquals(150.0, output.withCount("3").amount!!, 0.0)
        assertNull(output.withUnit(Suffix.GRAM).amount)
        assertNull(output.withCount("").product(start).unitPrice)
    }

    @Test fun smallUnitPriceStaysVisibleForBulkQuantities() {
        val estimate = RawEstimate(total = "1", isPerUnit = false).withQuantity(1000.0)
        assertEquals("0,001", estimate.price)
        assertEquals("1", RawEstimate(price = estimate.price).withQuantity(1000.0).total)
    }

    @Test fun outputKeepsEnteredTotalAndSavesUnroundedUnitPrice() {
        val estimate = RawEstimate(total = "100", isPerUnit = false).withQuantity(3.0)
        val output = curd.copy(count = "3", unit = Suffix.KILOGRAM).withEstimate(estimate)
        assertEquals("33,33", output.price)
        assertEquals(100.0, output.amount!!, 0.0)
        assertEquals(100.0 / 3, output.product(start).unitPrice!!, 0.0)
        val empty = output.withCount("")
        assertNull(empty.amount)
        assertNull(empty.product(start).unitPrice)
        val revised = empty.withCount("2,5")
        assertEquals("40", revised.price)
        assertEquals("100", revised.total)
        assertTrue(revised.validPrice())
        val perUnit = revised.withEstimate(RawEstimate(price = "5,5").withQuantity(2.5))
        assertEquals("16,5", perUnit.withCount("3").total)
        assertNull(perUnit.withEstimate(RawEstimate()).amount)
    }

    @Test fun rawEstimateKeepsManualTotalAcrossQuantityChanges() {
        val stock = listOf(milk.copy(unitPrice = null))
        val estimate = RawEstimate(total = "100,01", isPerUnit = false).withQuantity(6.0)
        val form = draft.copy(estimates = mapOf(milk.key to estimate))
        val revised = form.withRawCount(milk.key, "0").withRawCount(milk.key, "3")
        assertTrue(revised.validFor(5, stock, start))
        assertEquals("33,34", revised.estimates.getValue(milk.key).price)
        val raw = revised.ingredients(stock, Suffix.RUBLE).single()
        assertEquals(100.01, raw.priceAll!!, 0.0)
        assertEquals(100.01 / 3, raw.price!!, 0.0)
        assertEquals(180.0, revised.ingredients(listOf(milk), Suffix.RUBLE).single().priceAll!!, 0.0)
    }

    @Test fun exactDecimalRemainderCanBeUsedWithoutExceedingStock() {
        val stock = listOf(milk.copy(count = 0.3 - 0.1))
        assertTrue(draft.withRawCount(milk.key, "0,2").validFor(2, stock, start))
        assertFalse(draft.withRawCount(milk.key, "0,2001").validFor(2, stock, start))
    }

    @Test fun startMustNotBeLaterThanCurrentMinute() {
        val now = start.plusSeconds(12)
        val stock = listOf(milk)
        assertTrue(draft.copy(start = start.plusSeconds(59)).validFor(2, stock, now))
        for (future in listOf(start.plusMinutes(1), start.plusDays(1))) {
            val form = draft.copy(start = future)
            assertTrue(form.validFor(1, stock, now))
            assertFalse(form.validFor(2, stock, now))
            assertFalse(form.validFor(5, stock, now))
        }
    }

    @Test fun onlyConsumedLotsAreIncludedInIngredientCost() {
        val first = DomainExpensesTable(id = 1, title = "Молоко", count = 5.0, countSuffix = Suffix.LITERS,
            day = 1, month = 12, year = 2026, price = 100.0, category = null)
        val stock = processingStock(emptyList(), listOf(DomainTitleCountSuffix("Молоко", 8.0, Suffix.LITERS)),
            emptyList(), listOf(first, first.copy(id = 2, day = 2, price = 200.0)), DomainSettings())
        val form = draft.copy(raw = mapOf(stock.single().key to "4"))
        val raw = form.ingredients(stock, Suffix.RUBLE).single()
        // Осталось 3 л по 20 и 5 л по 40. Берём 3 л из первой покупки и 1 л из второй.
        assertEquals(25.0, raw.price!!, 0.0001)
        assertEquals(100.0, raw.priceAll!!, 0.0001)
    }

    @Test fun unpricedMilkRetainsManualEstimateWhenQuantityChanges() {
        val stock = listOf(milk.copy(unitPrice = null))
        assertNull(draft.ingredients(stock, Suffix.RUBLE).single().priceAll)
        val form = draft.copy(estimates = mapOf(milk.key to RawEstimate("60", "360")))
        val revised = form.withRawCount(milk.key, "3,5")
        val raw = revised.ingredients(stock, Suffix.RUBLE).single()
        assertEquals(60.0, raw.price!!, 0.0)
        assertEquals(210.0, raw.priceAll!!, 0.0)
        assertEquals(210.0, revised.estimates.getValue(milk.key).total.processingValue()!!, 0.0)
    }
}

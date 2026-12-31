package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.repository.*
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseFeedTest {
    @Test
    fun widgetKeepsGramsAndRejectsAnAggregateForMixedUnits() {
        val grams = batch(1, 3.0, Suffix.GRAM)
        val measure = calculateWarehouseFeed(listOf(grams)).summary.widgetMeasure()!!
        assertEquals(Suffix.GRAM, measure.unit)
        assertEquals(3.0, measure.current, 1e-9)
        assertEquals(3.0, measure.initial, 1e-9)
        assertNull(calculateWarehouseFeed(listOf(grams, batch(2, 1.0, Suffix.LITERS))).summary.widgetMeasure())
    }

    @Test
    fun widgetComparesActiveBatchesInTheSameUnitWithoutAddingLitresToKilograms() {
        val issue = FeedEvent("2026-11-19T08:00", null, 500.0, 25.0, false, emptyList())
        val snapshot = calculateWarehouseFeed(listOf(
            batch(1, 1500.0, Suffix.GRAM).copy(events = listOf(issue)),
            batch(2, 0.001, Suffix.TONS),
            batch(3, 10.0, Suffix.LITERS),
        ))
        assertEquals(2.5, snapshot.summary.initialKilograms, 1e-9)
        assertEquals(2.0, snapshot.summary.stockKilograms, 1e-9)
        assertEquals(1500.0, snapshot.rows.first().initialQuantity, 1e-9)
        assertEquals(10.0, snapshot.summary.initialWithoutMass[Suffix.LITERS]!!, 1e-9)
    }

    private fun batch(id: Long, quantity: Double, unit: Suffix, daily: Double? = null) =
        FeedBatch(id, "Партия $id", quantity, unit, 100.0, Suffix.RUBLE, "2026-11-18", null,
            emptyList(), daily?.let {
                FeedPlan(emptyList(), automatic = true, slots = listOf(FeedSlot("08:00", it)))
            }, daily?.let { "2026-11-19T08:00" }, null, emptyList())

    @Test
    fun convertsMassButKeepsIndependentSchedulesAndManualStock() {
        val snapshot = calculateWarehouseFeed(listOf(
            batch(1, 750.0, Suffix.GRAM, 250.0),
            batch(2, 1.0, Suffix.KILOGRAM, 0.25),
            batch(3, 0.003, Suffix.TONS, 0.001),
            batch(4, 2.0, Suffix.KILOGRAM),
            batch(5, 2.0, Suffix.LITERS, 1.0),
            batch(6, 3.0, Suffix.PIECES)
        ))
        assertEquals(6.75, snapshot.summary.stockKilograms, 1e-9)
        assertEquals(1.5, snapshot.summary.dailyKilograms, 1e-9)
        assertEquals(3, snapshot.summary.forecastDays)
        assertTrue(snapshot.summary.partialForecast)
        assertEquals(mapOf(Suffix.LITERS to 2.0, Suffix.PIECES to 3.0), snapshot.summary.stockWithoutMass)
        assertEquals(listOf(3, 4, 3, null, 2, null), snapshot.rows.map { it.daysEnd })
    }

    @Test
    fun onlyActualIssuesAndDisposalsReduceStockAndValue() {
        val original = batch(1, 2.0, Suffix.KILOGRAM, 0.5)
        val issue = FeedEvent("2026-11-19T08:00", null, 0.5, 25.0, false, emptyList())
        val partial = original.copy(events = listOf(issue))
        val exhausted = partial.copy(events = listOf(issue, issue.copy(quantity = 1.5, cost = 75.0, disposal = true)))
        val snapshot = calculateWarehouseFeed(listOf(partial, exhausted))
        assertEquals(3, snapshot.summary.forecastDays)
        assertEquals(1.5, snapshot.rows.single().weightAll, 1e-9)
        assertEquals(75.0, snapshot.rows.single().price, 1e-9)
        assertFalse(snapshot.summary.partialForecast)
        assertEquals(WarehouseFeedSummary(), calculateWarehouseFeed(listOf(exhausted)).summary)
    }

    @Test
    fun pausedAndManualStockWithoutForecast() {
        val batch = batch(1, 0.3, Suffix.KILOGRAM, 0.1)
        assertEquals(3, calculateWarehouseFeed(listOf(batch)).summary.forecastDays)
        assertNull(calculateWarehouseFeed(listOf(batch.copy(next = null))).summary.forecastDays)
    }
}

package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainRecyclingWithProducts
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.models.table.RecyclingInterruption
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class RecyclingJournalTest {
    private val milk = DomainWriteOffTable(
        title = "Молоко", count = 10.0, countSuffix = Suffix.LITERS, productOrigin = ProductOrigin.ADD,
        day = 12, month = 11, year = 2026, status = true, note = "", idPT = 1
    )
    private fun product(title: String, completed: Boolean) = RecyclingProductItem(
        DomainRecyclingProduct(
            title = title, count = 1.0, countSuffix = Suffix.KILOGRAM, idPT = 1,
            isCompleted = completed, readyDay = 15, readyMonth = 11, readyYear = 2026
        ), null, if (completed) 1f else 0.5f
    )
    private val partial = RecyclingItem(
        DomainRecycling(id = 3, day = 12, month = 11, year = 2026, idPT = 1),
        listOf(product("Сыр", false), product("Сыворотка", true)), listOf(milk)
    )
    private val received = partial.copy(products = listOf(product("Сыр", true)))

    @Test fun activeSearchMatchesRawOrAnyOutputIgnoringCaseAndPadding() {
        listOf(" мОлОкО ", "СЫР", "Ворот", "").forEach {
            assertTrue(partial.matchesJournal(it, completed = false))
        }
        assertFalse(partial.matchesJournal("масло", completed = false))
    }

    @Test fun partiallyReceivedIsActiveUntilLastOutput() {
        assertFalse(partial.matchesJournal("", completed = true))
        assertTrue(received.matchesJournal("", completed = true))
        assertFalse(received.matchesJournal("", completed = false))
        assertFalse(received.copy(products = emptyList()).matchesJournal("", completed = true))
    }

    @Test fun countsUseRussianCaseForSearchAndFilterButton() {
        assertEquals("Найдена одна партия", searchSummary(1))
        assertEquals("Найдено 11 партий", searchSummary(11))
        assertEquals("Найдена 21 партия", searchSummary(21))
        assertEquals("Найдены 22 партии", searchSummary(22))
        assertEquals("Показать 1 партию", showBatchesLabel(1))
        assertEquals("Показать 3 партии", showBatchesLabel(3))
        assertEquals("Показать 12 партий", showBatchesLabel(12))
    }

    @Test fun interruptedIsOnlyInHistoryAndGroupedByInterruptionDate() {
        val stopped = partial.copy(recycling = partial.recycling.copy(interruptedAt = "2026-11-14T11:00",
            interruption = RecyclingInterruption(
                partial.products.map { it.product }, partial.ingredients)))
        assertFalse(stopped.matchesJournal("", completed = false))
        assertFalse(stopped.matchesJournal("", completed = true))
        assertEquals(LocalDate.of(2026, 11, 14), stopped.historyMoment()?.toLocalDate())
        assertEquals(LocalDate.of(2026, 11, 15), received.historyMoment()?.toLocalDate())
    }

    @Test fun legacyInterruptionDoesNotUseReceiptDateOrAppearCompleted() {
        val batch = DomainRecyclingWithProducts(
            received.recycling, received.products.map { it.product }, emptyList(), interruptedByEvent = true
        )
        val stopped = batch.toRecyclingItem()
        assertTrue(stopped.isInterrupted)
        assertTrue(stopped.usesReceiptForm)
        assertFalse(stopped.matchesJournal("", completed = true))
        assertFalse(stopped.matchesJournal("", completed = false))
        assertNull(stopped.historyMoment())
        assertTrue(batch.copy(interruptedByEvent = false).toRecyclingItem().matchesJournal("", completed = true))
    }

    @Test fun progressFreezesAtInterruptionAndReceivedItemsStayComplete() {
        val snapshot = RecyclingInterruption(partial.products.map { it.product }, partial.ingredients)
        val batch = DomainRecyclingWithProducts(
            partial.recycling.copy(interruptedAt = "2026-11-13T12:00", interruption = snapshot),
            snapshot.products, snapshot.ingredients
        )
        val result = batch.toRecyclingItem(LocalDateTime.of(2027, 1, 1, 0, 0))
        assertEquals(0.5f, result.products.first().progress, 0.0001f)
        assertNull(result.products.first().minutesLeft)
        assertEquals(1f, result.products.last().progress, 0.0001f)
    }
}

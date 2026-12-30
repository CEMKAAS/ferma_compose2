package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class JournalDaysTest {
    @Test fun daysAreNewestFirstAndKeepOriginalRowOrderAndUndatedEntries() {
        val older = LocalDate.of(2025, 12, 31)
        val newer = LocalDate.of(2026, 1, 1)
        val rows = listOf(older to 5, null to 4, newer to 3, older to 2, null to 1)
        val days = groupJournalDays(rows) { it.first }
        assertEquals(listOf(newer, older, null), days.keys.toList())
        assertEquals(listOf(listOf(3), listOf(5, 2), listOf(4, 1)), days.values.map { group -> group.map { it.second } })
    }

    @Test fun yesterdayTakesPrecedenceOverYearAndOlderYearsStayVisible() {
        val today = LocalDate.of(2026, 1, 1)
        assertEquals("Сегодня", journalDayTitle(today, today))
        assertEquals("Вчера", journalDayTitle(LocalDate.of(2025, 12, 31), today))
        assertEquals("30 декабря 2025", journalDayTitle(LocalDate.of(2025, 12, 30), today))
        assertEquals("1 января", journalDayTitle(today, today.plusDays(2)))
        assertEquals("Без даты", journalDayTitle(null, today))
    }

    @Test fun positionCountUsesRussianFormsIncludingTeens() {
        assertEquals("1 позиция", journalPositionCount(1))
        assertEquals("2 позиции", journalPositionCount(2))
        assertEquals("5 позиций", journalPositionCount(5))
        assertEquals("11 позиций", journalPositionCount(11))
        assertEquals("14 позиций", journalPositionCount(14))
        assertEquals("21 позиция", journalPositionCount(21))
    }

    @Test fun feedTimestampsAndTransactionDatesUseTheSameCalendarDay() {
        val leapDay = LocalDate.of(2024, 2, 29)
        assertEquals(leapDay, journalDate("2024-02-29T23:59:59"))
        assertEquals(leapDay, journalDate("2024-02-29"))
        assertEquals(leapDay, journalDate(2024, 2, 29))
        assertNull(journalDate("2025-02-29T00:00"))
        assertNull(journalDate(""))
        assertNull(journalDate(0, 0, 0))
        assertNull(journalDate(2025, 2, 29))
    }
}

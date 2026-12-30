package com.zaroslikov.desing.components

import com.zaroslikov.desing.components.feature.formatFieldDate
import com.zaroslikov.desing.components.feature.parseFieldDate
import com.zaroslikov.desing.components.feature.toFieldDateInput
import com.zaroslikov.desing.components.feature.toPickerMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FieldDateTest {
    @Test
    fun usesRussianMonthNameAndAcceptsSingleDigitDates() {
        assertEquals("19 декабря 2026", formatFieldDate("19.12.2026"))
        assertEquals("2 мая 2026", formatFieldDate("02.05.2026"))
        assertEquals("2 мая 2026", formatFieldDate("2.5.2026"))
        assertEquals("14 ноября 2026", formatFieldDate("2026-11-14"))
    }

    @Test
    fun emptyAndInvalidDatesAreNotReplacedByAnotherDay() {
        assertEquals("", formatFieldDate(""))
        assertEquals("2026-02-29", formatFieldDate("2026-02-29"))
        assertEquals("29.02.2025", formatFieldDate("29.02.2025"))
        assertEquals("29 февраля 2024", formatFieldDate("29.02.2024"))
    }

    @Test
    fun pickerUsesUtcMidnightAndAlwaysReturnsTheOriginalNumericFormat() {
        val day = LocalDate.of(2026, 5, 2)
        assertEquals(day, parseFieldDate("02.05.2026"))
        assertEquals(day, parseFieldDate(" 02.05.2026 "))
        assertEquals(day, parseFieldDate("2026-05-02"))
        assertEquals(Instant.parse("2026-05-02T00:00:00Z").toEpochMilli(), day.toPickerMillis())
        assertEquals("02.05.2026", day.toFieldDateInput())
    }
}

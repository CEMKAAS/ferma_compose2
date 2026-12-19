package com.zaroslikov.desing.components

import androidx.compose.material3.ExperimentalMaterial3Api
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class SelectableDatesTest {
    @Test
    fun minimumIncludesTheBoundaryButRejectsEarlierDatesAndYears() {
        val minimum = LocalDate.of(2024, 2, 29).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dates = MinDateSelectableDates(minimum)

        assertFalse(dates.isSelectableDate(minimum - 1))
        assertTrue(dates.isSelectableDate(minimum))
        assertTrue(dates.isSelectableDate(minimum + 1))
        assertFalse(dates.isSelectableYear(2023))
        assertTrue(dates.isSelectableYear(2024))
        assertTrue(dates.isSelectableYear(2025))
    }

    @Test
    fun pastOrPresentAllowsTodayAndExcludesFutureUtcPickerDates() {
        val today = LocalDate.now(ZoneOffset.UTC)
        val todayMillis = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        // Запас в сутки исключает гонку, если во время теста наступит полночь UTC.
        val futureMillis = today.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        assertTrue(PastOrPresentSelectableDates.isSelectableDate(todayMillis))
        assertFalse(PastOrPresentSelectableDates.isSelectableDate(futureMillis))
    }
}

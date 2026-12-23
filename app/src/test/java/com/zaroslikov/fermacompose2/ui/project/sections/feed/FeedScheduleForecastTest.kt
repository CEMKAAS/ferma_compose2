package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent
import com.zaroslikov.domain.repository.FeedPlan
import com.zaroslikov.domain.repository.FeedPortion
import com.zaroslikov.domain.repository.FeedSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FeedScheduleForecastTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val morning = monday.atTime(7, 0)
    private val draft = FeedScheduleDraft.from(null).copy(start = monday, times = listOf("08:00", "18:00"))
    private val saved = FeedPlan(listOf(FeedPortion(1, 10.0)), automatic = true, start = monday.toString(),
        everyDays = 3, slots = listOf(FeedSlot("18:00", 6.0), FeedSlot("08:00", 4.0)))
    private val batch = FeedBatch(1, "Смесь", 14.0, Suffix.KILOGRAM, 0.0, Suffix.RUBLE, morning.toString(),
        null, emptyList(), saved, monday.atTime(18, 0).toString(), null,
        listOf(FeedEvent(monday.atTime(8, 0).toString(), null, 4.0, 0.0, false, emptyList())))

    @Test fun savedForecastUsesRemainingStockAndStartsAtTheStoredNextSlot() {
        assertEquals(FeedScheduleForecast(2, monday.plusDays(3), "08:00"), batch.stockForecast())
        val weekdays = saved.copy(everyDays = 1, weekdays = setOf(1, 5))
        assertEquals(FeedScheduleForecast(2, monday.plusDays(4), "08:00"),
            batch.copy(plan = weekdays).stockForecast())
    }

    @Test fun noDateWithoutAnAffordableScheduledServing() {
        assertNull(batch.copy(plan = null).stockForecast())
        assertNull(batch.copy(plan = saved.copy(automatic = false)).stockForecast())
        assertNull(batch.copy(plan = saved.copy(paused = true)).stockForecast())
        assertNull(batch.copy(next = null).stockForecast())
        assertNull(batch.copy(quantity = 9.0).stockForecast())
    }

    @Test fun planEndIsNotADepletionDateWhenFeedWillRemain() {
        val ending = batch.copy(plan = saved.copy(end = monday.toString()))
        assertNull(ending.stockForecast())
        assertEquals(FeedScheduleForecast(1, monday), ending.copy(quantity = 10.0).stockForecast())
    }

    @Test fun fiveFullDaysIncludeTheFirstDay() {
        assertEquals(FeedScheduleForecast(5, monday.plusDays(4)), draft.forecast(4.0, 40.0, morning))
    }

    @Test fun skipElapsedSlotsAndStopAtFirstUnaffordableServing() {
        val unequal = draft.copy(otherAmounts = listOf("6"))
        assertEquals(FeedScheduleForecast(2, monday.plusDays(1), "08:00"),
            unequal.forecast(4.0, 11.0, monday.atTime(8, 0)))
        assertNull(unequal.forecast(4.0, 5.0, monday.atTime(8, 1)))
        assertEquals(FeedScheduleForecast(1, monday.plusDays(1)),
            unequal.forecast(4.0, 10.0, monday.atTime(18, 30)))
    }

    @Test fun intervalIsAnchoredToStartAndEndIsInclusive() {
        val alternating = draft.copy(start = monday.minusDays(1), interval = "2", end = monday.plusDays(4))
        assertEquals(FeedScheduleForecast(2, monday.plusDays(3)), alternating.forecast(4.0, 40.0, morning))
        assertNull(alternating.copy(end = monday).forecast(4.0, 40.0, morning))
    }

    @Test fun selectedWeekdaysWrapAcrossWeeks() {
        val days = draft.copy(byWeekday = true, weekdays = setOf(3, 5))
        assertEquals(FeedScheduleForecast(5, monday.plusDays(16)), days.forecast(4.0, 40.0, morning))
        assertEquals(FeedScheduleForecast(3, monday.plusDays(9)),
            days.copy(end = monday.plusDays(9)).forecast(4.0, 40.0, morning))
    }

    @Test fun decimalQuantitiesAndReorderedTimesRetainTheirWeights() {
        val reordered = draft.copy(times = listOf("18:00", "08:00"), otherAmounts = listOf("0,1"))
        assertEquals(FeedScheduleForecast(2, monday.plusDays(1), "08:00"),
            reordered.forecast(0.2, 0.4, morning))
        assertNull(draft.copy(times = listOf("08:00", "08:00")).forecast(4.0, 40.0, morning))
        assertNull(draft.forecast(0.01, Double.MAX_VALUE, morning))
    }
}

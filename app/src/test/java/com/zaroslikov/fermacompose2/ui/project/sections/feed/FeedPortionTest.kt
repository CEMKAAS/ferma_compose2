package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.*
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class FeedPortionTest {
    @Test fun deviationComparesDailyMassInBothDirections() {
        assertEquals(0f, normDeviation(250.0, Suffix.GRAM, 0.25), 0f)
        assertEquals(0.25f, normDeviation(3.0, Suffix.KILOGRAM, 4.0), 0f)
        assertEquals(0.25f, normDeviation(5.0, Suffix.KILOGRAM, 4.0), 0f)
        assertEquals(0.75f, normDeviation(7.0, Suffix.KILOGRAM, 4.0), 0f)
        assertEquals(1f, normDeviation(12.0, Suffix.KILOGRAM, 4.0), 0f)
        assertEquals(0f, normDeviation(4.0, Suffix.LITERS, 4.0), 0f)
        assertEquals(0f, normDeviation(4.0, Suffix.KILOGRAM, 0.0), 0f)
        assertEquals(0f, normDeviation(Double.NaN, Suffix.KILOGRAM, 4.0), 0f)
    }

    @Test fun dailyShareIncludesDifferentPortionsWithoutMultiplyingHeadCount() {
        val schedule = FeedScheduleDraft.from(null).copy(times = listOf("08:00", "18:00"),
            otherAmounts = listOf("6"))
        val daily = schedule.slotsFor(4.0).sumOf { it.quantity }
        val share = portionRatio(1.0, 4.0)
        assertEquals(0f, normDeviation(daily * share, Suffix.KILOGRAM, 2.5), 0f)
    }

    @Test fun changingFrequencyKeepsFourKilosPerDay() {
        val norms = mapOf(1L to 1.0, 2L to 3.0)
        val schedule = FeedScheduleDraft.from(null).copy(times = listOf("08:00", "18:00"))
        val serving = servingByNorm(norms, schedule.times.size, true)
        assertEquals(mapOf(1L to 0.5, 2L to 1.5), serving.amounts())
        assertEquals(4.0, schedule.slotsFor(serving.amounts().values.sum()).sumOf { it.quantity }, 0.0)
        assertEquals(norms, servingByNorm(norms, 1, false).amounts())
        assertEquals(1.0, servingByNorm(norms, 4, true).amounts().values.sum(), 0.0)
    }

    @Test fun overflowNeverReachesTheShareIndicator() {
        assertEquals(0.0, portionRatio(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY), 0.0)
        assertEquals(0.0, portionRatio(Double.MAX_VALUE, 0.0), 0.0)
        assertNotNull(FeedScheduleDraft.from(null).copy(times = listOf("08:00", "18:00")).problem(Double.MAX_VALUE))
    }

    @Test fun equalDistributionCountsHeadsAndPreservesTotal() {
        val animals = listOf(FeedAnimal(1, "A", 2, 0.0, null, null), FeedAnimal(2, "B", 3, 0.0, null, null))
        val split = equalPortions(animals, "6,25")
        assertTrue(split.valid())
        assertEquals(mapOf(1L to 2.5, 2L to 3.75), split.amounts())
        assertFalse(equalPortions(animals, "").valid())
    }

    @Test fun dailyWeightsBecomeOneServingAndDistinctSlotsSurviveEditing() {
        val plan = FeedPlan(listOf(FeedPortion(1, 3.0), FeedPortion(2, 7.0)), true,
            start = "2026-12-01", slots = listOf(FeedSlot("08:00", 4.0), FeedSlot("18:00", 6.0)))
        val split = initialServing(plan)
        assertEquals(mapOf(1L to 1.2, 2L to 2.8), split.amounts())
        val draft = FeedScheduleDraft.from(plan)
        assertEquals(plan.slots, draft.slotsFor(4.0))
        assertEquals(listOf(3.0, 6.0), draft.slotsFor(3.0).map { it.quantity })
        assertNotNull(draft.copy(times = listOf("08:00", "08:00")).problem(4.0))
    }

    @Test fun manualIssueStartsWithTheNextServingWithoutChangingThePlan() {
        val plan = FeedPlan(listOf(FeedPortion(1, 5.0), FeedPortion(2, 5.0)), true,
            start = "2026-12-01", slots = listOf(FeedSlot("08:00", 4.0), FeedSlot("18:00", 6.0)))
        val batch = FeedBatch(7, "Смесь", 40.0, Suffix.KILOGRAM, 400.0, Suffix.RUBLE,
            "2026-12-01T07:00", null, emptyList(), plan, "2026-12-01T18:00", null, emptyList())
        val issue = PortionDraft(batch, manual = true)
        assertEquals(mapOf(1L to 3.0, 2L to 3.0), issue.split.value.amounts())
        assertEquals("6", issue.split.value.total)
        val edit = PortionDraft(batch, manual = false)
        assertEquals("4", edit.split.value.total)
        assertEquals(plan.slots, edit.schedule.value.slotsFor(4.0))
    }

    @Test fun defaultScheduleRepeatsWholeServingAndRejectsBadDates() {
        val draft = FeedScheduleDraft.from(null).copy(times = listOf("08:00", "18:00"))
        assertEquals(8.0, draft.slotsFor(4.0).sumOf { it.quantity }, 0.0)
        assertNotNull(draft.copy(end = draft.start.minusDays(1)).problem(4.0))
        assertNotNull(draft.copy(interval = "0").problem(4.0))
        assertNotNull(draft.copy(byWeekday = true).problem(4.0))
    }
}

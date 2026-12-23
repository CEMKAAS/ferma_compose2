package com.zaroslikov.fermacompose2.ui.project.finance.analysis

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent
import com.zaroslikov.domain.repository.FeedShare
import com.zaroslikov.domain.repository.FeedState
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedChargesTest {
    @Test
    fun usesAnimalIdAndPlannedDateAndExcludesPriorAllocations() {
        val issue = FeedEvent(
            actual = "2026-12-01T10:00", planned = "2026-11-30T08:00", quantity = 4.0, cost = 40.0,
            disposal = false, shares = listOf(
                FeedShare(1, "Куры", 5, 2.0, 20.0, 12.0),
                FeedShare(2, "Куры", 4, 2.0, 20.0, 0.0),
            )
        )
        val feed = FeedBatch(
            9, "Овёс", 20.0, Suffix.KILOGRAM, 200.0, Suffix.RUBLE, "2026-11-01", null,
            emptyList(), null, null, null, listOf(issue, issue.copy(planned = null))
        )
        val state = FeedState(batches = listOf(feed))
        assertEquals(
            mapOf(
                1L to mapOf(Suffix.RUBLE to FeedCostTotal(20.0, 12.0)),
                2L to mapOf(Suffix.RUBLE to FeedCostTotal(20.0, 0.0)),
            ),
            feedCharges(state, "2026-11-01", "2026-11-30")
        )
        val combined = feedCharges(state, "2026-11-01", "2026-12-01")
        assertEquals(FeedCostTotal(40.0, 24.0), combined.getValue(1L)[Suffix.RUBLE])
        assertEquals(FeedCostTotal(40.0, 0.0), combined.getValue(2L)[Suffix.RUBLE])
        assertEquals(4, animalFeedLines(setOf(1L, 2L), state.batches).size)
        assertEquals(2, animalFeedLines(setOf(2L), state.batches).size)
        assertEquals(40.0, animalFeedLines(setOf(1L), state.batches).sumOf { it.share.cost }, 0.0)
    }
}

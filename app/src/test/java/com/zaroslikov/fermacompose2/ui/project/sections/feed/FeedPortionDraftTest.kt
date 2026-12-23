package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.*
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedPortionDraftTest {
    private val first = FeedAnimal(1, "Зорька", 1, 0.0, null, null)
    private val second = FeedAnimal(2, "Милка", 1, 0.0, null, null)
    private val herd = FeedAnimal(3, "Телята", 3, 0.0, null, null, isGroup = true)
    private val plan = FeedPlan(listOf(FeedPortion(1, 3.0), FeedPortion(2, 1.0)),
        automatic = true, paused = true, start = "2026-12-01", weekdays = setOf(1, 3, 5),
        slots = listOf(FeedSlot("08:00", 4.0), FeedSlot("18:00", 6.0)))

    @Test fun reselectingTheSameAnimalsKeepsCustomShares() {
        assertEquals(plan, plan.withRecipients(listOf(second, first)))
    }

    @Test fun newRecipientsShareEachServingPerHeadWithoutChangingSchedule() {
        val updated = plan.withRecipients(listOf(first, herd))
        assertEquals(plan.copy(portions = listOf(FeedPortion(1, 1.0), FeedPortion(3, 3.0))), updated)
    }

    @Test fun addingARecipientToManualFeedingPreservesServingSizeAndMode() {
        val manual = FeedPlan(listOf(FeedPortion(1, 3.5)))
        val updated = manual.withRecipients(listOf(first, second))
        assertEquals(FeedPlan(listOf(FeedPortion(1, 1.75), FeedPortion(2, 1.75))), updated)
    }
}

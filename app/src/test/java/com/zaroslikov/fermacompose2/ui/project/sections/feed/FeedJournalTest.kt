package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

class FeedJournalTest {
    private val plan = FeedPlan(
        listOf(FeedPortion(1, 4.8), FeedPortion(2, 3.2)), automatic = true,
        start = "2026-12-21", slots = listOf(FeedSlot("08:00", 3.0), FeedSlot("18:00", 5.0))
    )
    private val event = FeedEvent("2026-12-21T08:00", null, 4.0, 40.0, false,
        listOf(FeedShare(1, "Зорька", 1, 4.0, 40.0, 40.0)))
    private val batch = FeedBatch(7, "Смесь", 40.0, Suffix.KILOGRAM, 400.0, Suffix.RUBLE,
        "2026-12-20T15:00", null, emptyList(), plan, "2026-12-21T18:00", null, listOf(event))

    @Test fun upcomingServingUsesSlotNotDailyWeight() {
        assertEquals(5.0, batch.servingSize(), 0.0)
        assertEquals(8L, batch.fullServings())
        assertEquals(9L, batch.copy(quantity = 41.0).fullServings())
        assertEquals(0L, batch.copy(quantity = 8.0).fullServings())
        assertTrue(batch.copy(quantity = 8.0).shortOnFeed())
        assertFalse(batch.copy(plan = null).shortOnFeed())
        assertNull(batch.copy(plan = null).fullServings())
    }

    @Test fun servingNormUsesTheEditedSlotOrAnUnambiguousManualPortion() {
        val morning = event.copy(actual = "2026-12-21T09:10", planned = "2026-12-21T08:00")
        assertEquals(3.0, batch.servingNorm(morning))
        assertNull(batch.servingNorm(morning.copy(planned = "2026-12-21T07:30")))
        assertNull(batch.servingNorm(event))
        val uniform = plan.copy(slots = plan.slots.map { it.copy(quantity = 2.0) })
        assertEquals(2.0, batch.copy(plan = uniform).servingNorm(event))
        val manual = batch.copy(plan = FeedPlan(plan.portions))
        assertEquals(8.0, manual.servingNorm(event))
        assertNull(manual.servingNorm(morning))
        assertNull(batch.copy(plan = null).servingNorm(event))
    }

    @Test fun manualServingsRespectFractionalUnits() {
        val manual = batch.copy(quantity = 0.3, events = emptyList(),
            plan = FeedPlan(listOf(FeedPortion(1, 0.1))), next = null)
        assertEquals(3L, manual.fullServings())
        val split = manual.copy(plan = FeedPlan(listOf(FeedPortion(1, 0.1), FeedPortion(2, 0.2))))
        assertEquals(1L, split.fullServings())
        assertEquals(1L, split.copy(quantity = 0.299999999999).fullServings())
        assertTrue(manual.matchesFeed("  смЕСЬ ", emptyMap()))
        assertFalse(manual.matchesFeed("сено", emptyMap()))
    }

    @Test fun deletionOnlyWarnsForRecipientsWithoutAnotherAssignedStock() {
        val cow = FeedAnimal(1, "Зорька", 1, 4.0, null, null)
        val calves = FeedAnimal(2, "Телята", 3, 6.0, null, null, isGroup = true)
        val animals = listOf(cow, calves).associateBy { it.id }
        val other = batch.copy(id = 8, plan = FeedPlan(listOf(FeedPortion(cow.id, 2.0))), next = null)
        assertEquals(listOf(calves), batch.recipientsWithoutFeed(listOf(batch, other), animals))
        val exhausted = other.copy(quantity = event.quantity)
        assertEquals(listOf(cow, calves), batch.recipientsWithoutFeed(listOf(batch, exhausted), animals))
        assertTrue(exhausted.recipientsWithoutFeed(listOf(exhausted), animals).isEmpty())
    }

    @Test fun deletionIgnoresHistoricalMissingAndUnassignedRecipients() {
        val former = FeedAnimal(1, "Зорька", 1, 4.0, null, null)
        val current = FeedAnimal(2, "Милка", 1, 3.0, null, null)
        val unassigned = FeedAnimal(3, "Марта", 1, 1.0, null, null)
        val animals = listOf(former, current, unassigned).associateBy { it.id }
        val updated = batch.copy(plan = plan.copy(portions = listOf(
            FeedPortion(current.id, 3.0), FeedPortion(unassigned.id, 0.0), FeedPortion(4, 1.0)
        )))
        assertEquals(listOf(current), updated.recipientsWithoutFeed(listOf(updated), animals))
    }

    @Test fun missingIngredientIsIndependentOfUnrelatedStock() {
        val oats = FeedKey("Овёс", ProductOrigin.ADD, Suffix.KILOGRAM)
        val other = oats.copy(title = "Сено")
        val mix = batch.copy(ingredients = listOf(FeedIngredient(FeedInput(oats, 1.0), 1.0, 0.0)))
        assertTrue(mix.missingIngredient(setOf(other)))
        assertFalse(mix.missingIngredient(setOf(oats, other)))
        assertFalse(batch.missingIngredient(emptySet()))
    }

    @Test fun anotherPurchaseOfTheSameProductCanReplaceTheReservedReceipt() {
        val oats = FeedKey("Овёс", ProductOrigin.EXPENSES, Suffix.KILOGRAM, sourceId = 15)
        val mix = batch.copy(ingredients = listOf(FeedIngredient(FeedInput(oats, 1.0), 1.0, 25.0)))
        val free = FeedStock(oats.copy(sourceId = 7), 3.0, listOf(FeedLot(7, 3.0, 120.0, 0.0, Suffix.RUBLE)))
        assertFalse(mix.missingIngredient(listOf(free).availableIngredients()))
        assertTrue(mix.missingIngredient(setOf(oats.copy(origin = ProductOrigin.ADD, sourceId = null))))
    }

    @Test fun journalOrdersAutomaticFeedingsByScheduledDayEvenWhenRecordedLater() {
        val automatic = event.copy(actual = "2026-12-21T08:39", planned = "2026-12-20T23:00")
        val late = event.copy(actual = "2026-12-21T08:39", planned = "2026-12-21T07:30")
        val journal = feedHistory(listOf(batch.copy(events = listOf(automatic, late, event))), "")
        assertEquals(listOf(event.actual, late.planned, automatic.planned, batch.created),
            journal.map { it.timestamp })
        assertEquals(listOf(event, late, automatic, null), journal.map { it.event })
    }

    @Test fun editingPastServingUsesRecordedPortionsEvenIfThePlanHasChanged() {
        val past = event.copy(planned = "2026-12-21T07:30", quantity = 0.3, shares = listOf(
            FeedShare(1, "Зорька", 1, 0.1, 1.0, 1.0),
            FeedShare(3, "Милка", 1, 0.2, 2.0, 2.0)
        ))
        val draft = PortionDraft(batch, manual = true, event = past)
        assertFalse(draft.auto.value)
        assertEquals("0.3", draft.split.value.total)
        assertEquals(mapOf(1L to 0.1, 3L to 0.2), draft.split.value.amounts())
        val resized = draft.split.value.resize("0,6").amounts()
        assertEquals(0.2, resized.getValue(1L), 1e-10)
        assertEquals(0.4, resized.getValue(3L), 1e-10)
    }

    @Test fun historicalGroupUsesItsRecordedHeadCountAndKeepsMissingRecipients() {
        val current = FeedAnimal(1, "Новая группа", 5, 1.25, null, null, isGroup = true)
        val past = event.copy(shares = listOf(
            FeedShare(1, "Козы", 2, 1.0, 10.0, 10.0),
            FeedShare(2, "Милка", 1, 3.0, 30.0, 30.0)
        ))
        val recipients = past.servingRecipients(listOf(current))
        assertEquals(listOf("Козы", "Милка"), recipients.map { it.name })
        assertEquals(2, recipients.first().heads)
        assertEquals(0.5, recipients.first().dailyKg, 0.0)
        assertEquals(0.0, recipients.last().dailyKg, 0.0)
    }

    @Test fun journalIncludesExhaustedBatchesAndSearchesHistoricalNames() {
        val exhausted = batch.copy(quantity = 4.0)
        val rows = feedHistory(listOf(exhausted), "")
        assertEquals(listOf(event, null), rows.map { it.event })
        assertEquals(listOf(event), feedHistory(listOf(exhausted), "зорь").map { it.event })
        assertTrue(feedHistory(listOf(exhausted), "Милка").isEmpty())
    }
}

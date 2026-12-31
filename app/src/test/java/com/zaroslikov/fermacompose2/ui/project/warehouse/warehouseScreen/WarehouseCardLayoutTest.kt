package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.enums.WarehouseCard
import com.zaroslikov.domain.models.enums.WarehouseCard.CALENDAR
import com.zaroslikov.domain.models.enums.WarehouseCard.FEED
import com.zaroslikov.domain.models.enums.WarehouseCard.GOODS
import com.zaroslikov.domain.models.enums.WarehouseCard.NOTES
import com.zaroslikov.domain.models.enums.WarehouseCard.PRODUCTION
import com.zaroslikov.domain.models.enums.WarehouseCard.RECYCLING
import com.zaroslikov.domain.models.enums.WarehouseCard.TASKS
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseCardSize.LARGE
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseCardSize.MEDIUM
import com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen.WarehouseCardSize.SMALL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseCardLayoutTest {
    @Test
    fun defaultSettingsKeepOriginalColumns() {
        val layout = WarehouseCardLayout.fromCodes(null)
        assertEquals(listOf(CALENDAR), layout.wideCards)
        assertEquals(
            listOf(
                WarehouseCardColumns(),
                WarehouseCardColumns(listOf(PRODUCTION, GOODS, NOTES), listOf(RECYCLING, FEED, TASKS)),
            ),
            layout.sections,
        )
        assertEquals(WarehouseCard.defaultOrder, layout.cards)
    }

    @Test
    fun legacySettingsAlternateColumnsOnBothSidesOfCalendarAndIgnoreDuplicates() {
        val layout = legacy(FEED, CALENDAR, GOODS, NOTES, TASKS, NOTES)
        assertEquals(
            listOf(WarehouseCardColumns(listOf(FEED)), WarehouseCardColumns(listOf(GOODS, TASKS), listOf(NOTES))),
            layout.sections,
        )
    }

    @Test
    fun movingAcrossColumnsDoesNotChangeNeighborsColumnOrRelativeOrder() {
        val layout = legacy(FEED, PRODUCTION, GOODS, TASKS, RECYCLING, NOTES)
        val moved = layout.move(TASKS, WarehouseCardDrop.Column(section = 0, column = 0, index = 1))
        assertEquals(WarehouseCardColumns(listOf(FEED, TASKS, GOODS, RECYCLING), listOf(PRODUCTION, NOTES)), moved.sections.single())
        assertEquals(moved, WarehouseCardLayout.fromCodes(moved.toCodes()))
        assertEquals(moved.cards, WarehouseCard.fromCodes(moved.toCodes()))
    }

    @Test
    fun compactCardsCanStackInOneColumnAndKeepTheirPositionsAfterReload() {
        val layout = legacy(FEED, PRODUCTION, GOODS, TASKS, RECYCLING, NOTES)
        val moved = layout.move(TASKS, WarehouseCardDrop.Column(section = 0, column = 1, index = 3))
        assertEquals(WarehouseCardColumns(listOf(FEED, GOODS, RECYCLING), listOf(PRODUCTION, NOTES, TASKS)), moved.sections.single())
        assertEquals(moved, WarehouseCardLayout.fromCodes(moved.toCodes()))
    }

    @Test
    fun calendarUsesAnIndependentInsertionIndexForEachColumn() {
        val layout = legacy(CALENDAR, FEED, PRODUCTION, GOODS, TASKS, RECYCLING, NOTES)
        val moved = layout.move(CALENDAR, WarehouseCardDrop.Column(section = 1, column = 1, index = 2, otherIndex = 1))
        assertEquals(
            listOf(
                WarehouseCardColumns(listOf(FEED), listOf(PRODUCTION, TASKS)),
                WarehouseCardColumns(listOf(GOODS, RECYCLING), listOf(NOTES)),
            ),
            moved.sections,
        )
        assertEquals(moved, WarehouseCardLayout.fromCodes(moved.toCodes()))
        assertEquals(layout, moved.move(CALENDAR, WarehouseCardDrop.Column(section = 0, column = 0, index = 0)))
    }

    @Test
    fun droppingOnCalendarCrossesTheDividerInTheSameColumn() {
        val layout = legacy(PRODUCTION, FEED, CALENDAR, GOODS, NOTES)
        val moved = layout.move(NOTES, WarehouseCardDrop.Wide(CALENDAR, below = false))
        assertEquals(
            listOf(WarehouseCardColumns(listOf(PRODUCTION), listOf(FEED, NOTES)), WarehouseCardColumns(listOf(GOODS))),
            moved.sections,
        )
    }

    @Test
    fun hidingCalendarJoinsColumnsAndRestoringAppendsCalendar() {
        val layout = legacy(FEED, PRODUCTION, CALENDAR, GOODS, TASKS, RECYCLING, NOTES)
        val hidden = layout.hide(CALENDAR)
        assertTrue(hidden.wideCards.isEmpty())
        assertEquals(WarehouseCardColumns(listOf(FEED, GOODS, RECYCLING), listOf(PRODUCTION, TASKS, NOTES)), hidden.sections.single())
        val restored = hidden.restore(CALENDAR)
        assertEquals(listOf(hidden.sections.single(), WarehouseCardColumns()), restored.sections)
        assertEquals(CALENDAR, restored.cards.last())
    }

    @Test
    fun addingLargeFeedPlacesItUnderCalendarAndPreservesBothColumns() {
        val original = legacy(CALENDAR, PRODUCTION, RECYCLING, NOTES, TASKS)
        val added = original.add(FEED, LARGE)
        assertEquals(listOf(CALENDAR, FEED, PRODUCTION, RECYCLING, NOTES, TASKS), added.cards)
        assertEquals(listOf(CALENDAR, FEED), added.wideCards)
        assertEquals(original.sections.last(), added.sections.last())
        assertEquals(added, WarehouseCardLayout.fromCodes(added.toCodes()))
    }

    @Test
    fun addingWideCardsToEmptyLayoutKeepsCalendarFirst() {
        val layout = legacy().add(FEED, LARGE).add(TASKS, LARGE).add(CALENDAR, LARGE)
        assertEquals(listOf(CALENDAR, FEED, TASKS), layout.wideCards)
        assertEquals(List(4) { WarehouseCardColumns() }, layout.sections)
        assertEquals(layout, WarehouseCardLayout.fromCodes(layout.toCodes()))
    }

    @Test
    fun addingNarrowWidgetUsesShorterColumnByHeightAndOverridesHiddenSize() {
        val original = legacy(PRODUCTION, TASKS).add(FEED, LARGE).hide(FEED)
        val added = original.add(FEED, MEDIUM)
        assertEquals(WarehouseCardColumns(listOf(PRODUCTION), listOf(TASKS, FEED)), added.sections.single())
        assertEquals(MEDIUM, added.sizeOf(FEED))
        assertFalse(added.toCodes().any { it.startsWith("@warehouse-size:feed:") })
        assertEquals(added, WarehouseCardLayout.fromCodes(added.toCodes()))
    }

    @Test
    fun addingAnyWidgetInChosenSizeRoundTripsAndIgnoresDuplicateTaps() {
        for (card in WarehouseCard.entries) {
            val hidden = WarehouseCardLayout.fromCodes(null).hide(card)
            for (size in WarehouseCardSize.entries) {
                val added = hidden.add(card, size)
                assertEquals(size, added.sizeOf(card))
                assertEquals(size == LARGE, card in added.wideCards)
                assertEquals(1, added.cards.count { it == card })
                assertEquals(added, added.add(card, size.next()))
                assertEquals(added, WarehouseCardLayout.fromCodes(added.toCodes()))
            }
        }
    }

    @Test
    fun emptyColumnAndCardVisibilityArePreservedOnReload() {
        val layout = legacy(PRODUCTION, TASKS).hide(PRODUCTION)
        assertEquals(WarehouseCardColumns(right = listOf(TASKS)), layout.sections.single())
        assertEquals(layout, WarehouseCardLayout.fromCodes(layout.toCodes()))
        assertEquals(WarehouseCardLayout.fromCodes(emptyList()), layout.hide(TASKS))

        val leftOnly = legacy(PRODUCTION, TASKS).move(TASKS, WarehouseCardDrop.Column(0, 0, 1))
        assertEquals(WarehouseCardColumns(listOf(PRODUCTION, TASKS)), leftOnly.sections.single())
        assertEquals(leftOnly, WarehouseCardLayout.fromCodes(leftOnly.toCodes()))
    }

    @Test
    fun adjacentActionsUseColumnOrderAndCanCrossCalendar() {
        val layout = legacy(FEED, PRODUCTION, CALENDAR, GOODS, TASKS, RECYCLING, NOTES)
        assertEquals(WarehouseCardDrop.Wide(CALENDAR, below = false), layout.adjacentDrop(TASKS, -1))
        assertEquals(WarehouseCardDrop.Column(section = 1, column = 1, index = 2), layout.adjacentDrop(TASKS, 1))
        assertNull(layout.adjacentDrop(NOTES, 1))
        assertEquals(layout, layout.move(FEED, WarehouseCardDrop.Column(section = 0, column = 0, index = 1)))
        assertEquals(layout, layout.move(FEED, WarehouseCardDrop.Column(section = 3, column = 0, index = 0)))
    }

    @Test
    fun allCardsCycleThroughThreeSizesAndRetainSizeWhenHidden() {
        for (card in WarehouseCard.entries) {
            var layout = WarehouseCardLayout.fromCodes(null)
            val initial = when (card) {
                CALENDAR -> LARGE
                TASKS, NOTES -> SMALL
                else -> MEDIUM
            }
            assertEquals(initial, layout.sizeOf(card))
            repeat(3) {
                val next = when (layout.sizeOf(card)) {
                    SMALL -> MEDIUM
                    MEDIUM -> LARGE
                    LARGE -> SMALL
                }
                layout = layout.resize(card)
                assertEquals(next, layout.sizeOf(card))
                assertEquals(next == LARGE, card in layout.wideCards)
                assertEquals(layout, WarehouseCardLayout.fromCodes(layout.toCodes()))
                val hidden = WarehouseCardLayout.fromCodes(layout.hide(card).toCodes())
                assertFalse(card in hidden.cards)
                assertEquals(next, hidden.restore(card).sizeOf(card))
                assertEquals(WarehouseCard.entries.size, layout.cards.distinct().size)
            }
            assertEquals(initial, layout.sizeOf(card))
        }
    }

    @Test
    fun expandingProductionReflowsRemainingCardsByHeight() {
        val layout = WarehouseCardLayout.fromCodes(null).resize(PRODUCTION)
        assertEquals(listOf(CALENDAR, PRODUCTION), layout.wideCards)
        assertEquals(
            listOf(
                WarehouseCardColumns(),
                WarehouseCardColumns(),
                WarehouseCardColumns(listOf(RECYCLING, FEED), listOf(GOODS, NOTES, TASKS)),
            ),
            layout.sections,
        )
        assertEquals(WarehouseCard.defaultOrder, layout.cards)
    }

    @Test
    fun wideCardsCanCrossOtherWideCardsAndSplitBothColumns() {
        val layout = WarehouseCardLayout.fromCodes(null).resize(PRODUCTION)
        val swapped = layout.move(PRODUCTION, requireNotNull(layout.adjacentDrop(PRODUCTION, -1)))
        assertEquals(listOf(PRODUCTION, CALENDAR), swapped.wideCards)
        val moved = swapped.move(PRODUCTION, WarehouseCardDrop.Column(2, 1, 2, 1))
        assertEquals(listOf(CALENDAR, PRODUCTION), moved.wideCards)
        assertEquals(WarehouseCardColumns(listOf(RECYCLING), listOf(GOODS, NOTES)), moved.sections[1])
        assertEquals(WarehouseCardColumns(listOf(FEED), listOf(TASKS)), moved.sections[2])
        assertEquals(moved, WarehouseCardLayout.fromCodes(moved.toCodes()))
        val above = moved.move(TASKS, WarehouseCardDrop.Wide(CALENDAR, below = false))
        assertEquals(listOf(TASKS), above.sections.first().right)
        assertEquals(above, WarehouseCardLayout.fromCodes(above.toCodes()))
    }

    @Test
    fun resizingCalendarKeepsReadingOrderAndReusesFreedSpace() {
        val original = WarehouseCardLayout.fromCodes(null)
        val smallCalendar = original.resize(CALENDAR)
        assertTrue(smallCalendar.wideCards.isEmpty())
        assertEquals(
            WarehouseCardColumns(listOf(CALENDAR, RECYCLING, FEED, TASKS), listOf(PRODUCTION, GOODS, NOTES)),
            smallCalendar.sections.single(),
        )
        assertEquals(original.cards, smallCalendar.cards)
        assertEquals(original, smallCalendar.resize(CALENDAR).resize(CALENDAR))
    }

    @Test
    fun allWideCardsCanBeMovedWithoutLosingEmptySections() {
        var layout = WarehouseCardLayout.fromCodes(null)
        for (card in WarehouseCard.entries) {
            repeat(2) { if (layout.sizeOf(card) != LARGE) layout = layout.resize(card) }
        }
        assertEquals(WarehouseCard.defaultOrder, layout.wideCards)
        val moved = layout.move(CALENDAR, WarehouseCardDrop.Wide(TASKS, below = true))
        assertEquals(WarehouseCard.defaultOrder.drop(1) + CALENDAR, moved.cards)
        assertEquals(List(8) { WarehouseCardColumns() }, moved.sections)
        assertEquals(moved, WarehouseCardLayout.fromCodes(moved.toCodes()))
    }

    @Test
    fun resizingOneSectionPreservesManualColumnsAndStableCodes() {
        val original = legacy(GOODS, PRODUCTION, CALENDAR, NOTES, TASKS, FEED)
            .move(GOODS, WarehouseCardDrop.Column(0, 1, 1))
        val resized = original.resize(NOTES).resize(TASKS)
        assertEquals(original.sections.first(), resized.sections.first())
        val codes = resized.toCodes()
        assertEquals(2, codes.count { it.startsWith("@warehouse-size:") })
        assertEquals(codes, WarehouseCardLayout.fromCodes(codes).toCodes())
        assertFalse(resized.resize(TASKS).resize(TASKS).toCodes().any { it.startsWith("@warehouse-size:tasks:") })
    }

    @Test
    fun legacyColumnMarkersAreRespectedAndUnknownSizesIgnored() {
        val old = listOf("notes", "feed", "@warehouse-columns", "@warehouse-right:notes")
        val layout = WarehouseCardLayout.fromCodes(old + listOf("@warehouse-size:feed:huge", "@warehouse-size:other:large"))
        assertEquals(WarehouseCardColumns(listOf(FEED), listOf(NOTES)), layout.sections.single())
        assertEquals(MEDIUM, layout.sizeOf(FEED))
        assertEquals(SMALL, layout.sizeOf(NOTES))
    }

    private fun legacy(vararg cards: WarehouseCard): WarehouseCardLayout =
        WarehouseCardLayout.fromCodes(cards.map(WarehouseCard::code))
}

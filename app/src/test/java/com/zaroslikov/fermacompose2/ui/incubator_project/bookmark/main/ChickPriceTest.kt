package com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChickPriceTest {
    @Test fun manualTotalIsNotRoundedToTheDisplayedUnitPrice() {
        val state = CompleteState(chicksBred = "3", chicksPrice = "100", pricePerChick = false)
        assertEquals(100.0, state.chickPriceForArchive()!! * 3, 0.0000001)
        assertEquals(25.0, state.copy(chicksBred = "4").chickPriceForArchive()!!, 0.0)
        assertNull(state.copy(chicksBred = "0").chickPriceForArchive())
        assertNull(state.copy(chicksBred = "").chickPriceForArchive())
    }

    @Test fun manualUnitPriceStaysFixedWhenChicksChange() {
        val state = CompleteState(chicksBred = "3", chicksPrice = "2,50", pricePerChick = true)
        assertEquals("7,5", state.chicksTotal)
        assertEquals("10", state.copy(chicksBred = "4").chicksTotal)
        assertEquals(2.5, state.chickPriceForArchive()!!, 0.0)
        assertNull(state.copy(chicksPrice = "").chickPriceForArchive())
    }
}

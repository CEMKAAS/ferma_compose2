package com.zaroslikov.fermacompose2.ui.project.sections.feed

import org.junit.Assert.*
import org.junit.Test

class FeedSplitTest {
    @Test
    fun percentTextRoundsHalfUpWithoutPaddingOrChangingOtherUnits() {
        assertEquals("12,35", 12.345.percentText())
        assertEquals("12,3", 12.3.percentText())
        assertEquals("100", 100.0.percentText())
        assertEquals("12,345", 12.345.pretty())
        assertTrue("12,".isPercentInput())
        assertTrue(".5".isPercentInput())
        assertFalse("0,0.1".isPercentInput())
    }

    @Test
    fun percentInputAcceptsTwoDecimalsOnlyWithoutRestrictingQuantities() {
        val manual = FeedSplit(mapOf(1 to "1", 2 to "2"))
        assertEquals("1,23456", manual.edit(1, "1,23456").fields[1])
        for (separator in listOf(".", ",")) {
            val split = manual.toggle().edit(1, "12${separator}34")
            assertEquals("12${separator}34", split.fields[1])
            assertSame(split, split.edit(1, "12${separator}345"))
            assertEquals("", split.edit(1, "").fields[1])
        }
    }

    @Test
    fun convertedPercentagesKeepExactRatiosAfterResizing() {
        val amounts = mapOf(1 to 1.0, 2 to 2.0, 3 to 3.0)
        val split = FeedSplit.from(amounts).toggle()
        assertEquals(listOf("16,67", "33,33", "50"), split.fields.values.toList())
        assertTrue(split.valid())
        assertEquals(amounts, split.amounts())
        assertEquals(mapOf(1 to 2.0, 2 to 4.0, 3 to 6.0), split.resize("12").amounts())
    }

    @Test
    fun roundedThirdsSumToOneHundredAndTinyAmountsStayValid() {
        for (values in listOf(listOf(1.0, 1.0, 1.0), listOf(0.00001, 1.0, 2.0))) {
            val split = FeedSplit.from(values.indices.associateWith { values[it] }).toggle()
            val shares = split.fields.values.map { it.replace(',', '.').toBigDecimal() }
            assertTrue(shares.all { it.scale() <= 2 })
            assertEquals(0, shares.sumOf { it }.compareTo(100.toBigDecimal()))
            assertTrue(split.valid())
            assertEquals(values, split.amounts().values.toList())
        }
    }

    @Test
    fun equalSharesReplacePreservedAmountsAndRespectNativeUnits() {
        val factor: (String) -> Double = { if (it == "g") .001 else 1.0 }
        val mix = FeedSplit.from(mapOf("g" to 250.0, "kg" to .75)).toggle(factor).equalShares()
        assertEquals("1", mix.total)
        assertEquals(listOf("50", "50"), mix.fields.values.toList())
        assertEquals(mapOf("g" to 500.0, "kg" to .5), mix.amounts(factor))
        val edited = mix.edit("g", "25").edit("kg", "75")
        assertEquals(mapOf("g" to 250.0, "kg" to .75), edited.amounts(factor))
    }

    @Test
    fun equalSharesRoundOnlyForDisplayEvenWhenWeightIsEnteredLater() {
        for (count in listOf(3, 7)) {
            val keys = (count downTo 1).toList()
            val split = FeedSplit(keys.associateWith { "" }, percent = true).equalShares()
            assertEquals(keys, split.fields.keys.toList())
            assertFalse(split.valid())
            val shares = split.fields.values.map { it.replace(',', '.').toBigDecimal() }
            assertTrue(shares.all { it.scale() <= 2 })
            assertEquals(0, shares.sumOf { it }.compareTo(100.toBigDecimal()))
            assertTrue(shares.max() - shares.min() <= "0.01".toBigDecimal())
            val mix = split.resize(count.toString())
            assertTrue(mix.valid())
            assertEquals(keys.associateWith { 1.0 }, mix.amounts())
            assertEquals(keys.associateWith { 1.0 }, mix.toggle().amounts())
            assertEquals(keys.associateWith { 2.0 }, mix.resize((2 * count).toString()).amounts())
        }
    }

    @Test
    fun equalSharesIgnoreEmptyAndManualSplits() {
        val empty = FeedSplit<Int>(percent = true)
        val manual = FeedSplit.from(mapOf(1 to 5.0, 2 to 7.0))
        assertSame(empty, empty.equalShares())
        assertSame(manual, manual.equalShares())
    }

    @Test
    fun togglingDoesNotRoundOrLoseRecipients() {
        val amounts = mapOf(1L to 1.0, 2L to 2.0, 3L to 4.123456789)
        var editor = FeedSplit.from(amounts)
        repeat(30) {
            editor = editor.toggle()
            assertTrue(editor.valid())
            assertEquals(amounts, editor.amounts())
        }
    }

    @Test
    fun mixUsesStockUnitsAndResizesWithoutChangingRatios() {
        val mass: (String) -> Double = { if (it == "g") .001 else 1.0 }
        val mix = FeedSplit.from(mapOf("g" to 250.0, "kg" to .75)).toggle(mass)
        assertEquals(25.0, mix.fields.getValue("g").number(), 0.0)
        assertEquals(mapOf("g" to 500.0, "kg" to 1.5), mix.resize("2").amounts(mass))
    }

    @Test
    fun editedPercentagesRequireCompletePositiveDistribution() {
        val initial = FeedSplit.from(mapOf(1L to 2.0, 2L to 2.0)).toggle()
        val partial = initial.edit(1L, "12,5")
        assertFalse(partial.valid())
        val full = partial.edit(2L, "87.5")
        assertTrue(full.valid())
        assertEquals(mapOf(1L to .5, 2L to 3.5), full.amounts())
        assertFalse(full.resize("0").valid())
        assertFalse(full.edit(1L, "").valid())
        assertFalse(full.edit(1L, null).valid())
    }
}

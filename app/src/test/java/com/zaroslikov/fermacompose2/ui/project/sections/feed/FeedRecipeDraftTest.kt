package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

class FeedRecipeDraftTest {
    private val grain = FeedKey("Ячмень", ProductOrigin.ADD, Suffix.GRAM)
    private val bags = FeedKey("Комбикорм", ProductOrigin.EXPENSES, Suffix.PIECES)
    private val rub = Suffix.RUBLE

    @Test
    fun firstTwelveIngredientsHaveDistinctColors() {
        val colors = (0 until 12).map(::ingredientColor)
        assertEquals(colors.size, colors.distinct().size)
    }

    @Test
    fun fixCompletesMissingShareAndPreservesMass() {
        val split = FeedSplit(mapOf(grain to "60", bags to "30"), percent = true, total = "40")
        val result = checkNotNull(split.completeShares())
        assertTrue(result.valid())
        assertEquals("60", result.fields[grain])
        assertEquals("40", result.fields[bags])
        assertEquals("40", result.total)
        assertNull(split.edit(grain, "100").completeShares())
        assertEquals("66,67", split.edit(grain, "33.33").completeShares()?.fields?.get(bags))
    }

    @Test
    fun previewKeepsSeparatePurchaseWeightsForSameTitle() {
        val first = bags.copy(sourceId = 8)
        val second = bags.copy(sourceId = 9)
        val inputs = listOf(FeedInput(second, 2.0, 5.0), FeedInput(first, 1.0, 20.0))
        val stock = listOf(
            FeedStock(first, 4.0, listOf(FeedLot(8, 4.0, 400.0, 0.0, rub))),
            FeedStock(second, 3.0, listOf(FeedLot(9, 3.0, 150.0, 0.0, rub)))
        )
        val preview = FeedMath.recipe(stock, inputs, rub).previewBatch("Комбикорм", inputs, rub)
        assertEquals(inputs, preview.ingredients.map { it.input })
        assertEquals(listOf(10.0, 20.0), preview.ingredients.map { it.quantity })
        assertEquals(listOf(100.0, 100.0), preview.ingredients.map { it.cost })
    }

    @Test
    fun previewKeepsLotCostsAndNativeUnitsWhenSplittingAcrossBags() {
        val inputs = listOf(FeedInput(grain, 2000.0), FeedInput(bags, 1.5, 40.0))
        val stock = listOf(
            FeedStock(grain, 5000.0, listOf(FeedLot(1, 5000.0, 0.0, 0.0, null))),
            FeedStock(bags, 2.0, listOf(FeedLot(2, 1.0, 100.0, 0.0, rub), FeedLot(3, 1.0, 120.0, 0.0, rub)))
        )
        val preview = FeedMath.recipe(stock, inputs, rub).previewBatch("Смесь", inputs, rub)
        assertEquals(62.0, preview.quantity, 0.0)
        assertEquals(160.0, preview.cost, 0.0)
        assertEquals(listOf(2000.0, 1.0, 0.5), preview.ingredients.map { it.input.amount })
        assertEquals(listOf(null, 40.0, 40.0), preview.ingredients.map { it.input.kgPerUnit })
        assertEquals(listOf(2.0, 40.0, 20.0), preview.ingredients.map { it.quantity })
        assertEquals(listOf(0.0, 100.0, 60.0), preview.ingredients.map { it.cost })
    }
}

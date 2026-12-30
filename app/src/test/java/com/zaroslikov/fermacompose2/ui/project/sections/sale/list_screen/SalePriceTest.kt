package com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen

import com.zaroslikov.fermacompose2.utils.ResourceProvider
import com.zaroslikov.desing.components.feature.calculatedUnitPrice
import com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry.EntryBookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SalePriceTest {
    private val reducer = SaleListReduce(object : ResourceProvider {
        override fun getString(id: Int) = error("Неожиданный запрос строки $id")
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any) =
            error("Неожиданный запрос строки $id")
    })

    private var state = SaleListState()
    private val product get() = state.currentProduct.product
    private fun send(intent: SaleListIntent) {
        state = reducer.reducer(state, intent)
    }

    @Test fun changingCountKeepsManualTotalWithoutSyntheticZero() {
        send(SaleListIntent.TitleChanged("Молоко"))
        send(SaleListIntent.PriceChanged("100", perUnit = false))
        send(SaleListIntent.CountChanged("3"))
        assertEquals("100", product.price)
        assertEquals("", product.priceAll)
        assertFalse(product.isAutoPrice)
        assertEquals("33,33", calculatedUnitPrice(product.price, product.count))
        assertTrue(state.currentProduct.errors.hasAnyError)
        send(SaleListIntent.CountChanged("0"))
        assertFalse(state.currentProduct.errors.hasAnyError)
    }

    @Test fun changingSidesAndClearingNeverReusesACalculatedValue() {
        send(SaleListIntent.CountChanged("2,5"))
        send(SaleListIntent.PriceChanged("1.11", perUnit = true))
        assertEquals("2,78", product.priceAll)
        send(SaleListIntent.CountChanged(""))
        assertEquals("", product.priceAll)
        assertEquals("1.11", product.price)
        send(SaleListIntent.CountChanged("4"))
        assertEquals("4,44", product.priceAll)
        send(SaleListIntent.PriceChanged("7,50", perUnit = false))
        assertEquals("1,88", calculatedUnitPrice(product.price, product.count))
        assertEquals("7,50", product.price)
        assertEquals("", product.priceAll)
        send(SaleListIntent.PriceChanged("", perUnit = true))
        assertEquals("", product.price)
        assertEquals("", product.priceAll)
        assertTrue(state.currentProduct.errors.isErrorPrice)
    }

    @Test fun templateWithDeferredQuantityKeepsItsUnitPrice() {
        send(SaleListIntent.RefreshEntryBottomSheetState(true, SaleProductState(), isTemplate = true))
        send(SaleListIntent.NameTemplateChanged("Молоко"))
        send(SaleListIntent.TitleChanged("Молоко"))
        send(SaleListIntent.CountTemplateChanged(true))
        send(SaleListIntent.PriceChanged("99,90", perUnit = true))
        assertTrue(state.currentProduct.errors.hasAnyError)
        assertTrue(product.isAutoPrice)
        assertEquals("", product.priceAll)
        send(SaleListIntent.CountTemplateChanged(false))
        assertFalse(state.currentProduct.errors.hasAnyError)
        send(SaleListIntent.CountChanged("10"))
        assertEquals("999", product.priceAll)
        assertTrue(state.currentProduct.errors.hasAnyError)
    }

    @Test fun eggsArePricedByInitialCountAndPriceIsOptional() {
        val eggs = EntryBookmark(title = "Закладка", incubatorCount = 100, rejectedCount = "2")
            .withCount("10").withPrice("25", true)
        assertEquals("250", eggs.priceAll)
        assertFalse(eggs.withCount("0").enabledButton())
        assertEquals("300", eggs.withCount("12").priceAll)
        assertTrue(eggs.withPrice("", true).enabledButton())
        val total = eggs.withPrice("200", false).withCount("20")
        assertEquals("200", total.price)
        assertEquals("", total.priceAll)
    }
}

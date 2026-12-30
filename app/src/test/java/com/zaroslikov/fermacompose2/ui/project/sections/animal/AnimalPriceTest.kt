package com.zaroslikov.fermacompose2.ui.project.sections.animal

import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.AnimalCountIntent
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.AnimalCountReduce
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.AnimalCountState
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count.CountItem
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination.AnimalVaccinationIntent
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination.AnimalVaccinationReduce
import com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.vaccination.AnimalVaccinationState
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalEntryState2
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalListIntent
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalListReduce
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.AnimalListState
import com.zaroslikov.fermacompose2.ui.project.sections.animal.list_screen.toFirstCount
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import org.junit.Assert.*
import org.junit.Test

class AnimalPriceTest {
    @Test fun pastedCountsUseTheSameNumberForPriceAndSave() {
        val reducer = AnimalCountReduce()
        val initial = AnimalCountState(currentProduct = CountItem(version = AnimalCountVersion.SALE))
        val priced = reducer.reducer(initial, AnimalCountIntent.PriceChanged("2", true))
        val decimal = reducer.reducer(priced, AnimalCountIntent.CountChanged("1,5")).currentProduct
        assertEquals(1.5, decimal.count.toDouble(), 0.0)
        assertEquals("3", decimal.priceAll)
        val grouped = reducer.reducer(priced, AnimalCountIntent.CountChanged("1 000")).currentProduct
        assertEquals("1000", grouped.count)
        assertEquals("2000", grouped.priceAll)
        val invalid = reducer.reducer(priced, AnimalCountIntent.CountChanged("1 0")).currentProduct
        assertFalse(invalid.hasAnyError)
        assertEquals("", invalid.priceAll)
    }

    @Test fun changingQuantityAndSwitchingToTotalKeepsTheLastInput() {
        val reducer = AnimalCountReduce()
        var state = AnimalCountState(currentProduct = CountItem(version = AnimalCountVersion.SALE))
        fun send(intent: AnimalCountIntent) { state = reducer.reducer(state, intent) }
        send(AnimalCountIntent.PriceChanged("2,25", true))
        assertEquals("", state.currentProduct.priceAll)
        send(AnimalCountIntent.CountChanged("4"))
        assertEquals("9", state.currentProduct.priceAll)
        send(AnimalCountIntent.CountChanged("0"))
        assertFalse(state.currentProduct.hasAnyError)
        assertEquals("", state.currentProduct.priceAll)
        send(AnimalCountIntent.PriceChanged("100", false))
        send(AnimalCountIntent.CountChanged("3"))
        assertTrue(state.currentProduct.hasAnyError)
        assertFalse(state.currentProduct.isAutoCalculate)
        assertEquals("100", state.currentProduct.price)
        assertEquals("", state.currentProduct.priceAll)
        send(AnimalCountIntent.PriceChanged("", false))
        assertFalse(state.currentProduct.hasAnyError)
    }

    @Test fun optionalVaccinationPriceCanBeCleared() {
        val reducer = AnimalVaccinationReduce()
        var state = AnimalVaccinationState()
        fun send(intent: AnimalVaccinationIntent) { state = reducer.reducer(state, intent) }
        send(AnimalVaccinationIntent.VaccinationChanged("Прививка"))
        send(AnimalVaccinationIntent.CountChanged("3"))
        send(AnimalVaccinationIntent.PriceChanged("2.55", true))
        assertEquals("7,65", state.currentProduct.priceAll)
        send(AnimalVaccinationIntent.PriceChanged("", true))
        assertEquals("", state.currentProduct.priceAll)
        assertTrue(state.currentProduct.hasAnyError)
    }

    @Test fun switchingToOneAnimalDoesNotSaveTheGroupCountOrTotal() {
        val reducer = AnimalListReduce(object : ResourceProvider {
            override fun getString(id: Int) = error("Строка $id")
            override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any) = error("Строка $id")
        })
        val initial = AnimalListState(currentProduct = AnimalEntryState2(isAnimalGroup = true, count = "4"))
        val group = reducer.reducer(initial, AnimalListIntent.PriceChanged("25", true))
        val purchase = group.currentProduct.toFirstCount(1, 1, Suffix.RUBLE, "").second!!
        assertEquals(100.0, purchase.priceAll!!, 0.0)
        val single = reducer.reducer(group, AnimalListIntent.AnimalGroupClicked(false))
        val (item, expense) = single.currentProduct.toFirstCount(1, 1, Suffix.RUBLE, "")
        assertEquals("1", item.count)
        assertEquals(25.0, expense!!.price, 0.0)
        assertNull(expense.priceAll)
    }
}

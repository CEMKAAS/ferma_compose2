package com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListIntent
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListReduce
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListState
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffProduct
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffProductState
import com.zaroslikov.fermacompose2.utils.ResourceProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseAndWriteOffPriceTest {
    private val resources = object : ResourceProvider {
        override fun getString(id: Int) = error("Неожиданный запрос строки $id")
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any) =
            error("Неожиданный запрос строки $id")
    }

    @Test fun expenseSharesFollowTheActualTotalWhenChangingDirection() {
        val reducer = ExpensesListReduce(resources)
        val animal = AnimalExpensesUi(
            id = 1L, name = "Бурёнка", type = "Корова", foodDay = 0.0, foodDaySuffix = Suffix.KILOGRAM,
            countAnimal = 1, idExpensesAnimal = 0L, ps = true, presentException = 25.0, price = 0.0
        )
        var state = ExpensesListState(currentProduct = ExpensesProductState(
            product = ExpensesProduct(title = "Сено", count = "4"),
            pickList = ExpensesPickList(animalList2 = listOf(animal))
        ))
        fun send(intent: ExpensesListIntent) {
            state = reducer.reducer(state, intent)
        }
        fun share() = state.currentProduct.pickList.animalList2.single().price

        send(ExpensesListIntent.PriceChanged("12,5", perUnit = true))
        assertEquals("50", state.currentProduct.product.priceAll)
        assertEquals(12.5, share(), 0.001)
        send(ExpensesListIntent.CountChanged("8"))
        assertEquals(25.0, share(), 0.001)
        send(ExpensesListIntent.PriceChanged("80", perUnit = false))
        send(ExpensesListIntent.CountChanged("2"))
        assertEquals("", state.currentProduct.product.priceAll)
        assertEquals(20.0, share(), 0.001)
        send(ExpensesListIntent.PriceChanged("", perUnit = false))
        assertFalse(state.currentProduct.errors.hasAnyError)
        assertEquals(0.0, share(), 0.001)
    }

    @Test fun writeOffAllowsMissingPriceButRequiresQuantity() {
        val reducer = WriteOffListReduce(resources)
        var state = WriteOffListState(currentProduct = WriteOffProductState(
            product = WriteOffProduct(title = "Сено")
        ))
        fun send(intent: WriteOffListIntent) {
            state = reducer.reducer(state, intent)
        }
        send(WriteOffListIntent.PriceChanged("5.5", perUnit = true))
        send(WriteOffListIntent.CountChanged("0"))
        assertEquals("", state.currentProduct.product.priceAll)
        assertFalse(state.currentProduct.errors.hasAnyError)
        send(WriteOffListIntent.CountChanged("2,5"))
        assertEquals("13,75", state.currentProduct.product.priceAll)
        send(WriteOffListIntent.PriceChanged("12", perUnit = false))
        assertEquals("", state.currentProduct.product.priceAll)
        assertEquals("12", state.currentProduct.product.price)
        send(WriteOffListIntent.PriceChanged("", perUnit = true))
        assertTrue(state.currentProduct.errors.hasAnyError)
        assertEquals("", state.currentProduct.product.priceAll)
    }
}

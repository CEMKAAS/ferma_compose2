package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class FarmValidatorTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val scope = FarmScope(13, Suffix.RUBLE)
    private val sale = SaleArgs("Молоко", 3.0, Suffix.LITERS, 0.1, date = today)

    private fun decode(args: WriteArgs) = FarmValidator.decode(FarmCommands.command(args), scope, today)

    @Test fun acceptsOnlyRegisteredCompleteWrites() {
        val valid = FarmCommands.command(sale)
        listOf(
            valid.copy(version = 2), valid.copy(name = "farm.undo"), valid.copy(access = Access.READ),
            valid.copy(required = emptySet()), valid.copy(arguments = sale.copy(needsPriceBasis = true)),
            FarmCommands.command(sale.copy(buyerChoices = listOf("Оля", "Олег"))),
            FarmCommands.command(sale.copy(priceTotal = 0.3)),
            FarmCommands.command(sale.copy(issue = FieldIssue(Field.DATE, "invalid_calendar_date")))
        ).forEach {
            assertThrows(IllegalArgumentException::class.java) { FarmValidator.decode(it, scope, today) }
        }
    }

    @Test fun usesExactAmountsAndPreservesBasis() {
        val byRate = decode(sale) as FarmChange.Sale
        assertEquals("0.3".toBigDecimal(), byRate.total.stripTrailingZeros())
        assertEquals(true, byRate.perUnit)
        assertEquals(ProductOrigin.SALE, byRate.origin)
        val byTotal = decode(sale.copy(pricePerUnit = null, priceTotal = 100.0)) as FarmChange.Sale
        assertEquals("33.33333333333333".toBigDecimal(), byTotal.price)
        assertEquals(false, byTotal.perUnit)
        val expense = decode(ExpenseArgs("Врач", null, null, null, 800.0, null, today)) as FarmChange.Expense
        assertEquals(1.toBigDecimal(), expense.count)
        assertEquals(Suffix.PIECES, expense.suffix)
        assertEquals(expense.total, expense.price)
    }

    @Test fun purchaseRecomputesOnlyTheKnownLegacyProduct() {
        val animal = AnimalArgs(null, "Куры", AnimalSpecies.CHICKEN, false, 3, today, 0.1 * 3, 0.1)
        val purchase = decode(animal) as FarmChange.Animal
        assertEquals("0.3".toBigDecimal(), purchase.total)
        assertEquals("0.1".toBigDecimal(), purchase.price)
        assertThrows(IllegalArgumentException::class.java) { decode(animal.copy(priceTotal = 0.31)) }
        assertThrows(IllegalArgumentException::class.java) { decode(animal.copy(priceTotal = null)) }
        assertThrows(IllegalArgumentException::class.java) { decode(animal.copy(species = AnimalSpecies.COW)) }
    }

    @Test fun rejectsBadReferencesDatesAndNumbers() {
        val production = ProductionArgs("Молоко", 1.0, Suffix.LITERS, today, AnimalRef(7, "Зорька", "Корова", false))
        assertEquals(7L, (decode(production) as FarmChange.Production).animal?.id)
        listOf(
            production.copy(animal = production.animal!!.copy(id = 0)),
            production.copy(date = today.plusDays(1)), production.copy(suffix = Suffix.DOLLAR),
            sale.copy(count = Double.POSITIVE_INFINITY), sale.copy(pricePerUnit = Double.NaN),
            sale.copy(count = 0.01, suffix = Suffix.HEADS), sale.copy(count = 1e-10),
            sale.copy(count = 1e16), sale.copy(count = 1.000000000000001),
            sale.copy(pricePerUnit = Double.MAX_VALUE), sale.copy(note = "а".repeat(4097)),
            sale.copy(title = "молоко\u0000масло")
        ).forEach { args -> assertThrows(IllegalArgumentException::class.java) { decode(args) } }
    }
}

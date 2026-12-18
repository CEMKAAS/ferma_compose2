package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class AmountCorrectionTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(KnownProduct("Сыр", Suffix.KILOGRAM), KnownProduct("Молоко", Suffix.LITERS))
    )
    private fun say(text: String, previous: Turn? = null) = nlu.turn(text, ctx, previous?.next ?: Dialogue())

    @Test fun priceEditCannotTruncateOrRestoreQuantity() {
        val initial = say("Продал 2,5 кг сыра по 300")
        val fixed = say("Исправь цену на 320", initial).command as ParsedCommand.AddSale
        assertEquals(2.5, fixed.count!!, 0.0)
        assertEquals(MissingSlot.PRICE_BASIS, fixed.missingSlot())
        val invalid = say("Продал −3 кг сыра по 300")
        val changed = say("Исправь цену на 320", invalid)
        for (turn in listOf(invalid, changed, say("По 320 за кг", changed))) {
            val sale = turn.command as ParsedCommand.AddSale
            assertNull(sale.count)
            assertEquals(MissingSlot.COUNT, sale.missingSlot())
        }
    }

    @Test fun cancelledCardCannotBeRevivedByYes() {
        val cancelled = say("Не записывай", say("Продал 3 кг сыра по 300"))
        assertEquals(ParsedCommand.Cancel, cancelled.command)
        assertNull(cancelled.next.write)
        assertNull(say("Да", cancelled).next.write)
    }

    @Test fun checkTotalInTheRateUnit() {
        val sale = say("Продал 750 г сыра по 60 рублей за кг, итого 45 рублей").command as ParsedCommand.AddSale
        assertEquals(0.75, sale.count!!, 0.0)
        assertEquals(60.0, sale.pricePerUnit!!, 0.0)
        assertNull(sale.priceTotal)
        assertNull(sale.missingSlot())
        val error = say("Продал 750 г сыра по 60 рублей за кг, итого 46 рублей").command as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE, error.missingSlot())
        assertNull(error.priceTotal)
        assertNull(error.pricePerUnit)
        val item = say("Купила вчера 750 граммов соли по 60 рублей за кг, категория Корма").command as ParsedCommand.AddExpense
        assertEquals(Suffix.KILOGRAM, item.suffix)
        assertEquals(0.75, item.count!!, 0.0)
        assertEquals("Корма", item.category)
    }

    @Test fun onlyExplicitPriceCanCreatePurchase() {
        val purchase = say("Купил 20 кур").command as ParsedCommand.AddAnimal
        assertEquals(20, purchase.count)
        assertNull(purchase.priceTotal)
        val group = say("Добавь 12 кур")
        val corrected = say("Исправь поголовье на восемь", group).command as ParsedCommand.AddAnimal
        assertEquals((group.command as ParsedCommand.AddAnimal).copy(count = 8), corrected)
        val priced = say("Купил 20 кур по 30 рублей")
        val fewer = say("Я пересчитал, исправь поголовье на пятнадцать", priced).command as ParsedCommand.AddAnimal
        assertEquals(15, fewer.count)
        assertEquals(450.0, fewer.priceTotal!!, 0.0)
        val fractional = say("Исправь поголовье на 6,75", group).command as ParsedCommand.AddAnimal
        assertEquals(MissingSlot.HEAD_COUNT, fractional.missingSlot())
        assertNull(fractional.priceTotal)
    }

    @Test fun spokenFractionsAndUnknownPackaging() {
        val milk = say("Надоил три литра с половиной молока").command as ParsedCommand.AddProduction
        assertEquals(3.5, milk.count!!, 0.0)
        assertNull(milk.missingSlot())
        val quarter = say("Поправь объём на литр с четвертью", Turn(milk, Dialogue(milk), null))
        assertEquals(milk.copy(count = 1.25), quarter.command)
        assertTrue(say("Продал 2 коробки яиц по 100").command is ParsedCommand.Unsupported)
    }

    @Test fun groupMarkerAndSpeciesCountAreNotPurchasePrices() {
        val group = say("Зарегистрируй трёх овец самок одной группой").command as ParsedCommand.AddAnimal
        assertEquals(3, group.count)
        assertNull(group.missingSlot())
        assertNull(group.priceTotal)
        val goat = say("Заведи карточку на одного козла, самец, кличка Орешек, вчера, примечание: безрогий")
            .command as ParsedCommand.AddAnimal
        assertEquals(1, goat.count)
        assertNull(goat.priceTotal)
        assertEquals("Орешек", goat.name)
    }

    @Test fun preserveAmbiguousRateUntilUserChoosesBasis() {
        val expense = say("Расход: гвозди 500 г, цена 120 рублей").command as ParsedCommand.AddExpense
        assertEquals(MissingSlot.PRICE_BASIS, expense.missingSlot())
        val sale = say("Продал 2,5 литра молока")
        val amount = say("Цена 200 рублей", sale)
        val total = say("За весь объём", amount).command as ParsedCommand.AddSale
        assertEquals(200.0, total.priceTotal!!, 0.0)
        assertNull(total.pricePerUnit)
        assertNull(total.missingSlot())
    }

    @Test fun preserveQuantityWhenChangingNoteOrCategory() {
        val purchase = say("Купил 4 кг крупы за 500 рублей")
        val item = purchase.command as ParsedCommand.AddExpense
        assertEquals(item.copy(category = "Транспорт"), say("Сменить категорию на Транспорт", purchase).command)
        assertEquals(item.copy(note = "молодой"), say("Измени примечание на: молодой", purchase).command)
        assertEquals(item.copy(note = "партия со склада"), say("Примечание замени на: партия со склада", purchase).command)
    }

    @Test fun unrelatedInvalidCorrectionCannotHideMissingExpenseQuantity() {
        val rejected = say("Купил -2 кг соли за 500 рублей")
        val expense = rejected.command as ParsedCommand.AddExpense
        assertNull(expense.count)
        assertEquals(MissingSlot.COUNT, expense.missingSlot())
        for (text in listOf("Исправь дату на завтра", "Исправь дату на неизвестную",
            "Исправь цену по 100 рублей за кг, итого 50 рублей, итого 60 рублей")) {
            val invalid = say(text, rejected)
            assertEquals(text, expense, invalid.next.write)
            val yesterday = say("Вчера", invalid).next.write as ParsedCommand.AddExpense
            assertEquals(text, MissingSlot.COUNT, yesterday.missingSlot())
            assertNull(yesterday.count)
        }
    }

    @Test fun mixedDateCorrectionDoesNotReturnPartiallyUpdatedCard() {
        val sale = say("Продал 2 кг сыра по 100")
        for (text in listOf("Поменяй дату на вчера и количество на 3 кг",
            "Поменяй дату на вчера, 3 кг", "Исправь дату на вчера, сумму на 350 рублей")) {
            val result = say(text, sale)
            assertFalse(text, result.command is ParsedCommand.Write)
            assertEquals(text, sale.command, result.next.write)
        }
    }
}

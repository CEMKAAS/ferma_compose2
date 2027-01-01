package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class BasicPhrasesTest {
    private val cow = KnownAnimal(7, "Зорька", "Корова", false)
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Сливки", Suffix.LITERS),
            KnownProduct("Молоко", Suffix.LITERS), KnownProduct("Огурцы", Suffix.KILOGRAM),
            KnownProduct("Морковь", Suffix.KILOGRAM), KnownProduct("Зерно", Suffix.KILOGRAM, true),
            KnownProduct("Мёд", Suffix.KILOGRAM), KnownProduct("Картофель", Suffix.KILOGRAM)
        ),
        animals = listOf(cow),
        today = LocalDate.of(2027, 1, 1)
    )
    private fun parse(text: String) = AssistantNlu().parse(text, ctx)

    @Test fun labelSeparatorIsNotANegativeQuantity() {
        val result = parse("Огурцы — 15 кг, это сегодняшний урожай") as ParsedCommand.AddProduction
        assertNull(result.missingSlot())
        assertEquals("Огурцы", result.title)
        assertEquals(15.0, result.count!!, 0.0)
        assertEquals(Suffix.KILOGRAM, result.suffix)
        for (text in listOf("Огурцы − 15 кг", "Огурцы - 15 кг", "Огурцы —15 кг",
            "Собрал — 15 кг огурцов", "— 15 кг огурцов", "Огурцы — минус 15 кг")) {
            val cmd = parse(text)
            assertFalse(text, cmd is ParsedCommand.Write && cmd.missingSlot() == null)
        }
    }

    @Test fun singleOperationLabelAllowsCatalogTitleBeforeDash() {
        val sale = parse("Продажа: картофель — 10 кг, всего 400 рублей") as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals(10.0, sale.count!!, 0.0)
        assertEquals(400.0, sale.priceTotal!!, 0.0)
        val production = parse("Продукция: огурцы — 15 кг") as ParsedCommand.AddProduction
        assertNull(production.missingSlot())
        assertEquals(15.0, production.count!!, 0.0)
        val expense = parse("Покупка: зерно — 4 кг, всего 140 рублей") as ParsedCommand.AddExpense
        assertNull(expense.missingSlot())
        assertEquals(4.0, expense.count!!, 0.0)
        for (prefix in listOf("Продажа картофель — ", "Продал картофель — ", "Продажа: картофель - ",
            "Продажа: картофель − ", "Продажа: картофель — -", "Продажа: картофель — минус ")) {
            val cmd = parse(prefix + "10 кг, всего 400 рублей")
            assertFalse(prefix, cmd is ParsedCommand.Write && cmd.missingSlot() == null)
        }
    }

    @Test fun placesAndPronounsAreNotAnimalReferences() {
        for ((text, expected) in listOf(
            "На сегодня у нас вышло 18 штук яиц" to "Яйца",
            "Приход с огорода: 6 кг моркови" to "Морковь",
            "С грядки собрал 2 кг огурцов" to "Огурцы",
            "С полей собрали 30 кг картофеля" to "Картофель",
            "С участка привезли 3 кг моркови" to "Морковь"
        )) {
            val result = parse(text) as ParsedCommand.AddProduction
            assertNull(text, result.missingSlot())
            assertEquals(expected, result.title)
            assertNull(result.animal)
        }
        for (prep in listOf("у", "от")) {
            val result = parse("Надоил 3 л молока $prep Зорьки") as ParsedCommand.AddProduction
            assertEquals(cow, result.animal)
            assertEquals(MissingSlot.ANIMAL, (parse("Надоил 3 л молока $prep Белки") as ParsedCommand.AddProduction).missingSlot())
        }
    }

    @Test fun deliveryToAGenericBuyerDoesNotCreateAnExpenseOrAnInventedName() {
        val sale = parse("Вчера 2 л сливок ушло покупателю по 180 руб за литр") as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertNull(sale.buyer)
        assertEquals(ctx.today.minusDays(1), sale.date)
        assertEquals("Сливки", sale.title)
        assertEquals(180.0, sale.pricePerUnit!!, 0.0)
        val unknown = parse("2 л сливок ушло покупателю Петрову по 180 руб") as ParsedCommand.AddSale
        assertEquals(MissingSlot.BUYER, unknown.missingSlot())
    }

    @Test fun currencyAloneDoesNotDecideWhetherToMultiply() {
        for (text in listOf("Продал 10 яиц 120 рублей", "Купил 4 кг зерна 140 ₽")) {
            assertEquals(text, MissingSlot.PRICE_BASIS, (parse(text) as ParsedCommand.Write).missingSlot())
        }
    }

    @Test fun proceedsForAQuotedQuantityAreTotalRevenue() {
        val sale = parse("Выручила за 2 кг мёда 900 рублей") as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals("Мёд", sale.title)
        assertEquals(2.0, sale.count!!, 0.0)
        assertEquals(900.0, sale.priceTotal!!, 0.0)
        assertNull(sale.pricePerUnit)
        val query = parse("Сколько выручила за 2 кг мёда?")
        assertFalse(query is ParsedCommand.Write)
    }

    @Test fun genericDeliveryCanPrecedeQuantityButNotAnUnknownBuyerName() {
        val sale = parse("Отдали покупателю 15 кг картофеля по 30 ₽") as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals("Картофель", sale.title)
        assertEquals(15.0, sale.count!!, 0.0)
        assertEquals(30.0, sale.pricePerUnit!!, 0.0)
        assertNull(sale.buyer)
        val named = parse("Отдали покупателю Карпову 15 кг картофеля по 30 ₽") as ParsedCommand.AddSale
        assertEquals(MissingSlot.BUYER, named.missingSlot())
    }

    @Test fun oneAfterExplicitRateIsNotASecondQuantity() {
        val sale = parse("Яиц продано 10 шт. по 12 руб. за 1 шт.") as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals(10.0, sale.count!!, 0.0)
        assertEquals(12.0, sale.pricePerUnit!!, 0.0)
        for (text in listOf("Продал 10 яиц по 12 руб. за 1 кг", "Продал 20 шт. яиц по 100 руб. за 1 десяток",
            "Продал 10 шт. яиц по 24 руб. за 2 шт.")) {
            val parsed = parse(text)
            assertFalse(text, parsed is ParsedCommand.Write && parsed.missingSlot() == null)
        }
    }

    @Test fun aTotalCannotAlsoBeAPerPieceRate() {
        for (price in listOf("итого 120 руб/шт", "за всю партию 120 рублей за штуку",
            "по 120 рублей за партию", "на сумму 120 руб за штуку", "по цене 120 рублей за всю партию")) {
            val sale = parse("Продал 10 яиц $price") as ParsedCommand.AddSale
            assertNotNull(price, sale.missingSlot())
            assertNull(price, sale.pricePerUnit)
            assertNull(price, sale.priceTotal)
        }
        val rate = parse("Продал 10 яиц за 12 рублей за штуку") as ParsedCommand.AddSale
        assertNull(rate.missingSlot())
        assertEquals(12.0, rate.pricePerUnit!!, 0.0)
    }

    @Test fun packageCountDoesNotImplyAPerPiecePrice() {
        for (text in listOf("Продал 2 десятка яиц по 100 рублей", "Продал десяток яиц 100 рублей",
            "Продал дюжину яиц по 100 рублей", "Купил два десятка яиц по 100 рублей")) {
            val draft = parse(text) as ParsedCommand.Write
            assertEquals(text, MissingSlot.PRICE_BASIS, draft.missingSlot())
            val repeat = AssistantNlu().turn("да", ctx, Dialogue(write = draft))
            assertEquals(text, MissingSlot.PRICE_BASIS, repeat.next.write?.missingSlot())
        }
        val pieces = parse("Продал 2 десятка яиц по 10 рублей за штуку") as ParsedCommand.AddSale
        assertNull(pieces.missingSlot())
        assertEquals(20.0, pieces.count!!, 0.0)
        assertEquals(10.0, pieces.pricePerUnit!!, 0.0)
        val total = parse("Продал 2 десятка яиц за 200 рублей всего") as ParsedCommand.AddSale
        assertNull(total.missingSlot())
        assertEquals(200.0, total.priceTotal!!, 0.0)
    }

    @Test fun shortCurrencyAnswerStillNeedsAPriceBasis() {
        val draft = parse("Продал 10 яиц") as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE, draft.missingSlot())
        val ambiguous = AssistantNlu().parse("12 рублей", ctx, draft) as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE_BASIS, ambiguous.missingSlot())
        val rate = AssistantNlu().parse("за штуку", ctx, ambiguous) as ParsedCommand.AddSale
        assertNull(rate.missingSlot())
        assertEquals(12.0, rate.pricePerUnit!!, 0.0)
        assertEquals(10.0, rate.count!!, 0.0)
        val total = AssistantNlu().parse("за всё", ctx, ambiguous) as ParsedCommand.AddSale
        assertNull(total.missingSlot())
        assertEquals(12.0, total.priceTotal!!, 0.0)
    }

    @Test fun packagePricingStaysAmbiguousUntilPiecesOrTotalAreNamed() {
        val nlu = AssistantNlu()
        for (text in listOf("Продал 2 десятка яиц", "Продал дюжину яиц", "Купил два десятка яиц")) {
            val draft = parse(text) as ParsedCommand.Write
            assertEquals(text, MissingSlot.PRICE, draft.missingSlot())
            var state = Dialogue(write = draft)
            for (answer in listOf("по 100 рублей", "за единицу", "да")) {
                state = nlu.turn(answer, ctx, state).next
                assertNotNull("$text → $answer", state.write?.missingSlot())
            }
            val asTotal = nlu.turn("за всё 200 рублей", ctx, state).next.write!!
            assertNull(text, asTotal.missingSlot())
            val asRate = nlu.turn("по 10 рублей за штуку", ctx, state).next.write!!
            assertNull(text, asRate.missingSlot())
            if (asRate is ParsedCommand.AddSale) {
                assertEquals(10.0, asRate.pricePerUnit!!, 0.0)
                assertEquals(if ("дюжину" in text) 12.0 else 20.0, asRate.count!!, 0.0)
            }
        }
        val oneTurn = parse("Продал 2 десятка яиц по 100 рублей за единицу") as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE_BASIS, oneTurn.missingSlot())
        val ambiguous = parse("Продал 2 десятка яиц по 100 рублей") as ParsedCommand.AddSale
        val repeated = nlu.turn("за единицу", ctx, Dialogue(write = ambiguous))
        assertEquals(MissingSlot.PRICE_BASIS, repeated.next.write?.missingSlot())
    }

    @Test fun explicitRatesStaySeparateFromTheBatchTotal() {
        for (price in listOf("по 12", "по цене 12 руб за единицу", "12 руб/шт", "12 ₽/шт",
            "цена за штуку 12 рублей", "12 рублей за каждую штуку", "по 12 за шт, итого 120 рублей")) {
            val sale = parse("Продал 10 яиц $price") as ParsedCommand.AddSale
            assertNull(price, sale.missingSlot())
            assertEquals(price, 12.0, sale.pricePerUnit!!, 0.0)
            assertNull(price, sale.priceTotal)
        }
        for (price in listOf("за 120 рублей", "за всю партию 120 рублей", "120 руб за партию",
            "на сумму 120", "итого 120 ₽", "120 рублей всего", "за всё 120 рублей", "выручил 120 рублей")) {
            val sale = parse("Продал 10 яиц $price") as ParsedCommand.AddSale
            assertNull(price, sale.missingSlot())
            assertEquals(price, 120.0, sale.priceTotal!!, 0.0)
            assertNull(price, sale.pricePerUnit)
        }
        val wrongUnit = parse("Продал 10 яиц 12 руб/кг")
        assertFalse(wrongUnit is ParsedCommand.Write && wrongUnit.missingSlot() == null)
        val conflict = parse("Продал 10 яиц по 12 за штуку, итого 130 рублей")
        assertFalse(conflict is ParsedCommand.Write && conflict.missingSlot() == null)
    }
}

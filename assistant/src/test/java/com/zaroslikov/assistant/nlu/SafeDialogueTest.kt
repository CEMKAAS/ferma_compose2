package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SafeDialogueTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Молоко", Suffix.LITERS),
            KnownProduct("Молоко", Suffix.LITERS, true),
            KnownProduct("Яйца", Suffix.PIECES),
            KnownProduct("Сыр", Suffix.KILOGRAM)
        ),
        buyers = listOf("Магазин Север, первый", "Магазин Север, второй"),
        animals = listOf(KnownAnimal(8, "Белка", "Коза", false), KnownAnimal(9, "Белка", "Корова", false)),
        today = LocalDate.of(2026, 11, 28)
    )
    private fun parse(text: String, pending: ParsedCommand.Write? = null) = nlu.parse(text, ctx, pending)
    private fun noProposal(vararg examples: String) = examples.forEach {
        val result = parse(it)
        assertFalse("$it → $result", result is ParsedCommand.Write && result.missingSlot() == null)
    }

    @Test fun refusalsAndUnrelatedRequests() {
        noProposal("Вчера молоко не продавала", "Не купил 20 кг зерна за 300",
            "Если бы я продала килограмм мёда, выручила бы 700 рублей", "Если продам 3 кг сыра по 70",
            "Добавь задачу купить 10 кг зерна", "Событие осмотр ульев 30 ноября 2026",
            "Запиши 4 литра своего молока и 6 штук яиц", "Продала сыр и купила соль, всё по 100 рублей",
            "Собрал 5 яиц и 2 кг сыра", "Переключись на вторую ферму и потрать там 500 рублей")
        assertEquals(ParsedCommand.Cancel, parse("Не записывай расход на бензин"))
        assertEquals(ParsedCommand.Cancel, parse("Нет, убери её"))
    }

    @Test fun invalidAmountsAndDates() {
        noProposal("Добавь минус 2 килограмма сыра", "Собрал −7 яиц", "Добавь -3 л молока",
            "Запиши 2,5 коровы", "Внеси семь с половиной кур", "Добавь 0 кур",
            "Добавь 2147483648 коз", "Продала свой мёд 1 кг по минус 50 рублей",
            "Купила корм за 1..5 рубля", "Купил зерно за -7 евро", "Купила 1 кг зерна за 100 долларов",
            "Получила 2 кг сыра 29 февраля 2026", "Внеси 7 яиц 31.04.2026",
            "Запиши 3 кг сыра 2026-13-01", "Продано 1 кг своего сыра по 700 рублей, итого 600 рублей",
            "Продал 10 яиц по 10 рублей за всё 80 рублей", "Продал 2 кг сыра по 0")
    }

    @Test fun unitsAndScale() {
        val milk = parse("Внеси надой 500 миллилитров своего молока") as ParsedCommand.AddProduction
        assertEquals(0.5, milk.count!!, 0.0)
        assertEquals(Suffix.LITERS, milk.suffix)
        val cheese = parse("Собрал 1250 г сыра") as ParsedCommand.AddProduction
        assertEquals(1.25, cheese.count!!, 0.0)
        assertEquals(Suffix.KILOGRAM, cheese.suffix)
        val sale = parse("Продал 2 кг сыра за 1,5 тысячи рублей") as ParsedCommand.AddSale
        assertEquals(1500.0, sale.priceTotal!!, 0.0)
        assertEquals(2500000.0, tokenizeRu("2,5 млн").single().number!!, 0.0)
        noProposal("Добавь 4 литра сыра", "Продай 5 кг яиц по 7 рублей")
    }

    @Test fun priceCorrectionKeepsSaleAndResetsBasis() {
        val sale = parse("Продал 10 яиц по 12 рублей") as ParsedCommand.AddSale
        val corrected = parse("Нет, 12 за все", sale) as ParsedCommand.AddSale
        assertEquals(sale.copy(priceTotal = 12.0, pricePerUnit = null), corrected)
        assertEquals(sale.copy(pricePerUnit = 18.0), parse("Исправь, по 18 за штуку", corrected))
        assertEquals(sale.copy(priceTotal = 40.0, pricePerUnit = null),
            parse("Исправь: 40 рублей всего, не за штуку", sale))
        assertEquals(ParsedCommand.Cancel, parse("Нет", sale))
        assertEquals(ParsedCommand.Confirm, parse("Да, записывай", sale))
    }

    @Test fun clarificationKeepsPriceQuantityAndOrigin() {
        val sale = parse("Продажа молока 4 литра за 320 рублей всего Магазину Север") as ParsedCommand.AddSale
        assertNotNull(sale.missingSlot())
        val own = parse("Своего", sale) as ParsedCommand.AddSale
        assertEquals(ProductOrigin.ADD, own.productOrigin)
        assertNotNull(own.missingSlot())
        val done = parse("Первому магазину", own) as ParsedCommand.AddSale
        assertNull(done.missingSlot())
        assertEquals(320.0, done.priceTotal!!, 0.0)
        assertEquals(4.0, done.count!!, 0.0)
        assertEquals(ctx.buyers.first(), done.buyer)
        val other = parse("Продал 3 литра молока по 50") as ParsedCommand.AddSale
        assertNotNull(other.missingSlot())
        assertEquals(ProductOrigin.EXPENSES, (parse("Покупного", other) as ParsedCommand.AddSale).productOrigin)
    }

    @Test fun correctionAndClarificationAreDifferent() {
        val draft = parse("Хочу внести продажу своего сыра") as ParsedCommand.AddSale
        val weighed = parse("Два килограмма", draft) as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE, weighed.missingSlot())
        val ambiguous = parse("800", weighed) as ParsedCommand.AddSale
        assertNotNull(ambiguous.missingSlot())
        val done = parse("800 рублей за всё", ambiguous) as ParsedCommand.AddSale
        assertEquals(weighed.copy(priceTotal = 800.0), done)
        val milk = parse("Запиши продукцию: своё молоко 5 литров") as ParsedCommand.AddProduction
        assertEquals(milk.copy(count = 6.5), parse("Поправка: шесть с половиной литров", milk))
        assertEquals(milk.copy(date = ctx.today.minusDays(1)), parse("Исправь дату на вчера", milk))
        noProposal("Добавь 1 литр своего молока от козы Ласточки", "Надоила 3 литра от Белки")
    }

    @Test fun unitsSurviveFollowUps() {
        val milk = parse("Продал 500 мл молока за 40") as ParsedCommand.AddSale
        val own = parse("Своего", milk) as ParsedCommand.AddSale
        assertEquals(0.5, own.count!!, 0.0)
        assertEquals(Suffix.LITERS, own.suffix)
        val bags = parse("Купил 2 мешка комбикорма") as ParsedCommand.AddExpense
        val priced = parse("За 2400", bags) as ParsedCommand.AddExpense
        assertNotNull(priced.missingSlot())
        val weighed = parse("40 кг", priced) as ParsedCommand.AddExpense
        assertNull(weighed.missingSlot())
        assertEquals(40.0, weighed.count!!, 0.0)
        assertEquals(2400.0, weighed.priceTotal!!, 0.0)
        noProposal("Продал 20 яиц по 100 рублей за десяток", "Продал 2 кг сыра по 100 за литр")
        val cheese = parse("Продал 2 кг сыра") as ParsedCommand.AddSale
        assertFalse(parse("по 100 за литр", cheese) is ParsedCommand.AddSale)
    }

    @Test fun unrelatedWordsDontReplaceFields() {
        val sale = parse("Продал 10 яиц по 12") as ParsedCommand.AddSale
        assertFalse(parse("2 кг сыра", sale) is ParsedCommand.AddSale)
        assertFalse(parse("Исправь на сыр", sale) is ParsedCommand.AddSale)
        val buyerCtx = ctx.copy(buyers = listOf("Сыр и вино", "Фермер"))
        val plain = nlu.parse("Продал 2 кг сыра по 100", buyerCtx) as ParsedCommand.AddSale
        assertNull(plain.buyer)
        val withNote = nlu.parse("Продал 2 кг сыра по 100, примечание Фермер", buyerCtx) as ParsedCommand.AddSale
        assertNull(withNote.buyer)
    }

    @Test fun invalidSlotCanBeReplacedWithoutLosingOtherFields() {
        val noQuantity = parse("Продажа своего сыра 0 кг по 600 рублей") as ParsedCommand.AddSale
        assertEquals(MissingSlot.COUNT, noQuantity.missingSlot())
        val corrected = parse("3 килограмма", noQuantity) as ParsedCommand.AddSale
        assertEquals(600.0, corrected.pricePerUnit!!, 0.0)
        assertEquals(3.0, corrected.count!!, 0.0)
        val noPrice = parse("Продано 2 литра своего молока по NaN рублей") as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE, noPrice.missingSlot())
        assertEquals(noPrice.copy(pricePerUnit = 80.0), parse("по 80", noPrice))
        val amount = parse("800", noPrice) as ParsedCommand.AddSale
        assertEquals(noPrice.copy(pricePerUnit = 800.0), parse("за единицу", amount))
        val cheese = parse("Вчера добавь 1 кг сыра") as ParsedCommand.AddProduction
        assertEquals(ctx.today, (parse("Уточнение: дата сегодняшняя", cheese) as ParsedCommand.AddProduction).date)
    }

    @Test fun similarNamesNeedAChoice() {
        val similar = ctx.copy(productTitles = listOf(
            KnownProduct("Сыр мягкий", Suffix.KILOGRAM), KnownProduct("Сыр твёрдый", Suffix.KILOGRAM)
        ))
        val selection = nlu.parse("Продала 2 кг сыра по 300", similar) as ParsedCommand.AddSale
        assertEquals(MissingSlot.TITLE, selection.missingSlot())
        val chosen = nlu.parse("Сыр мягкий", similar, selection) as ParsedCommand.AddSale
        assertEquals("Сыр мягкий", chosen.title)
        assertEquals(300.0, chosen.pricePerUnit!!, 0.0)
        assertNull(chosen.missingSlot())
        val animals = parse("Надоила 4 л молока от Белки") as ParsedCommand.AddProduction
        assertEquals(9L, (parse("Корова", animals) as ParsedCommand.AddProduction).animal?.id)
    }
}

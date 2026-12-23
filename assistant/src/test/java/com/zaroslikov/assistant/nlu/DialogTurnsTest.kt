package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DialogTurnsTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Сыр", Suffix.KILOGRAM), KnownProduct("Мёд", Suffix.KILOGRAM),
            KnownProduct("Молоко", Suffix.LITERS), KnownProduct("Молоко", Suffix.LITERS, true),
            KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Яйца", Suffix.UNITS)
        ),
        buyers = listOf("Учебный покупатель А", "Учебный покупатель Б"),
        today = LocalDate.of(2026, 11, 28)
    )
    private fun parse(text: String, pending: ParsedCommand.Write? = null) = nlu.parse(text, ctx, pending)

    @Test fun correctionsKeepAllUnrelatedSaleFields() {
        val draft = parse("Продала сыр учебному покупателю А по 950 рублей за килограмм") as ParsedCommand.AddSale
        val ready = parse("Восемьсот граммов", draft) as ParsedCommand.AddSale
        assertEquals(0.8, ready.count!!, 0.0)
        assertNull(ready.missingSlot())
        val changed = parse("Смени покупателя на Учебный покупатель Б", ready) as ParsedCommand.AddSale
        assertEquals(ready.copy(buyer = ctx.buyers.last()), changed)
        val dated = parse("Измени дату на позавчера", changed) as ParsedCommand.AddSale
        val noted = parse("Добавь примечание: самовывоз", dated) as ParsedCommand.AddSale
        assertEquals(changed.copy(date = ctx.today.minusDays(2), note = "самовывоз"), noted)
        val total = parse("Исправь сумму на 820 рублей за всё", noted)
        assertEquals(noted.copy(priceTotal = 820.0, pricePerUnit = null), total)
        val ambiguous = parse("Измени цену на 900 рублей", noted) as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE_BASIS, ambiguous.missingSlot())
        assertEquals(noted.copy(priceTotal = 900.0, pricePerUnit = null), parse("За всё", ambiguous))
    }

    @Test fun newProductRequiresFreshUnitAndOrigin() {
        val initial = parse("Продала 2 кг сыра по 350 рублей") as ParsedCommand.AddSale
        val switched = parse("Замени товар на молоко", initial) as ParsedCommand.AddSale
        assertEquals(MissingSlot.ORIGIN, switched.missingSlot())
        assertNull(switched.count)
        assertNull(switched.pricePerUnit)
        val selected = parse("Покупного", switched) as ParsedCommand.AddSale
        assertEquals(ProductOrigin.EXPENSES, selected.productOrigin)
        assertEquals(Suffix.LITERS, selected.suffix)
        assertEquals(MissingSlot.COUNT, selected.missingSlot())
    }

    @Test fun changeExpenseQuantityAndPrice() {
        val first = parse("Вчера купил 3 литра краски") as ParsedCommand.AddExpense
        val priced = parse("За всё 1260 рублей", first) as ParsedCommand.AddExpense
        val corrected = parse("Поправь объём на 4 литра", priced)
        assertEquals(priced.copy(count = 4.0), corrected)
    }

    @Test fun newWriteNeedsChoiceAndCancellationDominatesCorrection() {
        val card = parse("Собрал 1 кг мёда") as ParsedCommand.AddProduction
        val question = parse("А ещё купила соль за 50 рублей", card) as ParsedCommand.Clarify
        assertEquals("pending_action", question.field)
        assertEquals(ParsedCommand.Confirm, parse("Оставь первую карточку", card))
        assertEquals(ParsedCommand.Cancel, parse("Исправь вес на 3 кг, но не записывай", card))
        assertEquals(ParsedCommand.Cancel, parse("Купил насос за 4100 рублей, но расход не вноси"))
    }

    @Test fun conversationAndUnsupportedOperationsProduceNoWrite() {
        for (text in listOf(
            "Расскажи короткую добрую шутку про петуха", "Сочини сказку про козу Белку",
            "Запиши возврат покупателю 420 рублей за 1 кг сыра", "Вернул клиенту 320 рублей за молоко",
            "Спиши испорченные 3 кг мёда в утиль", "Утилизируй два килограмма сыра",
            "Собрал 3 кг сыра и продал 2 кг мёда", "Купила соль и купила перчатки за сто рублей",
            "Добавь 2 кг сыра и продай его за 700 рублей"
        )) assertFalse(text, parse(text) is ParsedCommand.Write)
    }

    @Test fun analyticsAsksForUnitOrOrigin() {
        val eggs = parse("Покажи выручку за вчера от продажи яиц") as ParsedCommand.Clarify
        assertEquals("unit", eggs.field)
        assertEquals(2, eggs.products.size)
        val milk = parse("Покажи запасы молока") as ParsedCommand.Clarify
        assertEquals("product_id", milk.field)
        val own = nlu.analysis(requireNotNull(milk.analysis), ctx, tokenizeRu("Своего"), milk.products)
        assertEquals(ProductOrigin.ADD, (own as ParsedCommand.Analysis).selectedProduct?.origin)
    }
}

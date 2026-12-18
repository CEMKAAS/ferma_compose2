package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class ExtractionTest {
    private val group = KnownAnimal(7, "Несушки", "Куры", true)
    private val ctx = NluContext(
        animals = listOf(group, group.copy(id = 8, isGroup = false)),
        productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Сыр", Suffix.KILOGRAM)),
        buyers = listOf("Магазин Север, первый", "Магазин Север, второй")
    )

    @Test fun groupMarkerRestrictsCandidates() {
        for (text in listOf("Собрал от группы Несушки 32 штуки яиц вчера", "От группы Несушки получили 7 штук яиц")) {
            assertEquals(group, SlotExtractor(tokenizeRu(text), ctx).production().animal)
        }
    }

    @Test fun unitRateDoesNotInventOneLitre() {
        for (text in listOf("Купил дизель по 67 рублей за литр", "Купила краску по 200 рублей за литр")) {
            val item = SlotExtractor(tokenizeRu(text), ctx).expense()
            assertNull(item.count)
            assertEquals(Suffix.LITERS, item.suffix)
            assertEquals(MissingSlot.COUNT, item.missingSlot())
        }
    }

    @Test fun expenseNeedsPriceBasis() {
        val expense = SlotExtractor(tokenizeRu("Купила 3 кг пшена, цена 105 рублей"), ctx).expense()
        assertEquals(MissingSlot.PRICE_BASIS, expense.missingSlot())
        val total = SlotExtractor(tokenizeRu("Приобрели 5 литров краски, цена 900 рублей за всё"), ctx).expense()
        assertEquals("Краска", total.title)
        assertEquals(900.0, total.priceTotal!!, 0.0)
        assertNull(total.pricePerUnit)
        assertNull(total.missingSlot())
    }

    @Test fun amountAloneDoesNotSupplyProductQuantity() {
        val item = SlotExtractor(tokenizeRu("Купил насос за 3500 рублей, категория Инвентарь"), ctx).expense()
        assertEquals("Насос", item.title)
        assertEquals("Инвентарь", item.category)
        assertNull(item.count)
        assertNull(item.suffix)
        assertNull(item.missingSlot())
    }

    @Test fun contradictoryPriceDoesNotBecomeTotal() {
        val item = SlotExtractor(tokenizeRu("Продал 2 кг сыра по 700 рублей за всё"), ctx).sale()
        assertEquals(MissingSlot.PRICE, item.missingSlot())
        assertNull(item.priceTotal)
        assertNull(item.pricePerUnit)
    }

    @Test fun sameNamedShopsNeedBranch() {
        fun sale(shop: String) = SlotExtractor(tokenizeRu("Продали $shop 2 кг сыра по 700"), ctx).sale()
        assertEquals(ctx.buyers, sale("магазину Север").buyerChoices)
        assertEquals(ctx.buyers.first(), sale("первому магазину Север").buyer)
        assertEquals(ctx.buyers.last(), sale("магазину Север, второму").buyer)
    }

    @Test fun noteNumbersAndDatesAreNotBusinessFields() {
        val item = SlotExtractor(tokenizeRu("Продал 2 кг сыра за 900, примечание заказ 12 вчера"), ctx).sale()
        assertEquals("заказ 12 вчера", item.note)
        assertEquals(ctx.today, item.date)
        assertEquals(2.0, item.count!!, 0.0)
    }
}

package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test

class KopecksTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES)))

    @Test fun priceWithKopecksDoesNotOverrideQuantity() {
        val text = "В продажи занеси по 13 рублей 75 копеек за штуку сорок штук яиц"
        val sale = nlu.parse(text, ctx) as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals(40.0, sale.count!!, 0.0)
        assertEquals(13.75, sale.pricePerUnit!!, 0.0)
        assertNull(sale.priceTotal)
        val total = nlu.parse("Продала 4 яйца за 52 рубля 5 копеек", ctx) as ParsedCommand.AddSale
        assertEquals(52.05, total.priceTotal!!, 0.0)
    }

    @Test fun offsetsCoverWholeAmountAndCurrency() {
        val text = "  за 1 200₽ 09 коп., по 4 рубля 21 копейке"
        val result = nlu.detailedTurn(text, ctx)
        assertEquals(listOf("за", "1 200₽ 09", "коп", "по", "4 рубля 21", "копейке"),
            result.spans.map(text::substring))
        assertEquals(listOf(1200.09, 4.21), tokenizeRu(text).mapNotNull { it.number })
        assertEquals(tokenizeRu(text).size, result.spans.size)
    }

    @Test fun signIsAppliedToTheEntireAmount() {
        for ((text, expected) in listOf("−0 рублей 50 копеек" to -0.5,
            "минус три рубля сорок пять копеек" to -3.45, "12 руб. 00 коп." to 12.0)) {
            assertEquals(expected, tokenizeRu(text).mapNotNull { it.number }.single(), 0.0)
        }
    }

    @Test fun invalidPartsAreNeverSilentlyDropped() {
        for (price in listOf("13 рублей 100 копеек", "13 рублей -5 копеек", "13 рублей 0,5 копейки",
            "13,5 рубля 25 копеек", "13 евро 25 копеек", "13 рублей 00 коп. 50 коп.",
            "9007199254740992 рубля 1 копейка", "9".repeat(400) + " рублей 1 копейка")) {
            assertTrue(price, nlu.parse("Продал 10 яиц по $price", ctx) is ParsedCommand.Unsupported)
        }
    }
}

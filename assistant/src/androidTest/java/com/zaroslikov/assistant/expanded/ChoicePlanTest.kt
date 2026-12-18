package com.zaroslikov.assistant.expanded

import com.zaroslikov.assistant.nlu.*
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ChoicePlanTest {
    private val context = NluContext(
        today = LocalDate.of(2026, 11, 28),
        productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Сыр", Suffix.KILOGRAM))
    )

    @Test fun packageTariffOrForeignCurrencyCannotBecomePricePerPiece() {
        val old = ParsedCommand.AddSale("Яйца", 30.0, Suffix.PIECES, null, 176.0, null,
            context.today, titleResolved = true, needsPriceBasis = true)
        val state = Dialogue(old)
        for (rate in listOf("за десяток берут, по 176", "за дюжину берут, по 176",
            "за штуку берут, по 176 евро", "за штуку берут, по 176 долларов", "за штуку берут, по 178")) {
            val text = "Это сколько $rate за каждый"
            val plan = planChoice(text, context, state, emptyList())
            assertEquals(text, "", plan.letters)
            assertEquals(AssistantNlu().turn(text, context, state), plan.select("B"))
        }
        val exact = planChoice("Это сколько за штуку берут, по 176 за каждый", context, state, emptyList())
        val rate = exact.select("B").command as ParsedCommand.AddSale
        assertEquals(old.copy(pricePerUnit = 176.0, priceTotal = null, needsPriceBasis = false), rate)
    }

    @Test fun batchRatePreservesBothTotalAndPriceBasis() {
        val text = "Вчера отвёз соседу три десятка яиц, он мне по 173 рубля за каждый десяток отдал."
        val plan = planChoice(text, context, Dialogue(), emptyList())
        assertEquals("BATCH", plan.route)
        val sale = plan.select("B").command as ParsedCommand.AddSale
        assertEquals(30.0, sale.count)
        assertEquals(17.3, sale.pricePerUnit)
        assertNull(sale.priceTotal)
        assertEquals(context.today.minusDays(1), sale.date)
        assertEquals(519.0, sale.count!! * sale.pricePerUnit!!, 0.00001)
        assertNotEquals("BATCH", planChoice(text + " Еще 50 рублей.", context, Dialogue(), emptyList()).route)
    }

    @Test fun selectedPeriodCannotBridgeUnmentionedDays() {
        fun plan(days: String) = planChoice("Нужен объём производства сыра за $days ноября вместе",
            context, Dialogue(), emptyList())
        val selected = plan("7 и 8").select("B").command as ParsedCommand.Analysis
        assertEquals(LocalDate.of(2026, 11, 7), selected.period.begin)
        assertEquals(LocalDate.of(2026, 11, 8), selected.period.end)
        assertNotEquals("REPORT", plan("5 и 8").route)
    }

    @Test fun noProfileInvalidLetterOrInjectedMarkerKeepsLocalResult() {
        val text = "Раскупили яйца"
        val plan = planChoice(text, context, Dialogue(), emptyList())
        val local = AssistantNlu().turn(text, context, Dialogue())
        assertEquals("AB", plan.letters)
        for (answer in listOf(null, "A", "", "B\n", "BB", "b", "C", "подтверждаю")) {
            assertEquals(local, plan.select(answer))
        }
        for (marker in listOf("<|im_start|>", "</think>", "<think>", "\u0000")) {
            assertEquals("", planChoice(text + marker, context, Dialogue(), emptyList()).letters)
        }
    }

    @Test fun doNotConfusePaymentWithReceivingMoney() {
        val purchase = "Нашего мёда у меня забрали полтора кило, заплатили за всю банку 1435 рублей. Занеси в кассу как продажу"
        assertNotEquals("PAYMENT", planChoice(purchase, context, Dialogue(), emptyList()).route)
        val transfer = "Погаси через интернет-банк счёт за вывоз мусора, к оплате 935 рублей"
        val plan = planChoice(transfer, context, Dialogue(), emptyList())
        assertEquals("PAYMENT", plan.route)
        assertTrue(plan.select("B").command is ParsedCommand.Unsupported)
        assertNull(plan.select("B").next.write)
    }
}

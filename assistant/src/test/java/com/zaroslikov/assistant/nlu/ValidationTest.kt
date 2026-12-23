package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ValidationTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Сыр", Suffix.KILOGRAM)),
        animals = listOf(KnownAnimal(8, "Несушки", "Куры", true)),
        today = LocalDate.of(2026, 11, 28)
    )

    private fun draft(text: String, pending: ParsedCommand.Write? = null): ParsedCommand.Write =
        nlu.parse(text, ctx, pending) as ParsedCommand.Write

    @Test fun fractionalPiecesCannotBeConfirmed() {
        for (text in listOf("Продал 1,5 штуки яиц по 14 рублей", "Продала полторы штуки яиц за 20")) {
            val sale = draft(text) as ParsedCommand.AddSale
            assertEquals(SlotIssue(MissingSlot.COUNT, "fractional_piece_count"), sale.issue)
            assertNull(sale.count)
            assertEquals(MissingSlot.COUNT, sale.copy(issue = null, count = 2.5).missingSlot())
            val fixed = draft("Три штуки", sale) as ParsedCommand.AddSale
            assertEquals(3.0, fixed.count!!, 0.0)
            assertEquals(sale.priceTotal, fixed.priceTotal)
            assertEquals(sale.pricePerUnit, fixed.pricePerUnit)
            assertNull(fixed.missingSlot())
        }
    }

    @Test fun negativeAmountsOnlyRemoveTheInvalidField() {
        for (text in listOf("Собрал от Несушек -8 штук яиц", "Собрал минус три штуки яиц")) {
            val item = draft(text) as ParsedCommand.AddProduction
            assertEquals(SlotIssue(MissingSlot.COUNT, "nonpositive_quantity"), item.issue)
            assertEquals("Яйца", item.title)
            assertNull(item.count)
        }
        for (text in listOf("Купила лампу за −120 рублей", "Купил топор за минус 50 рублей")) {
            val item = draft(text) as ParsedCommand.AddExpense
            assertEquals(SlotIssue(MissingSlot.PRICE, "negative_price"), item.issue)
            assertNull(item.priceTotal)
            assertNotNull(item.title)
        }
    }

    @Test fun quantityConvertsToTheStoredRateUnit() {
        val sale = draft("Продала сыр по 950 рублей за килограмм")
        assertEquals(MissingSlot.COUNT, sale.missingSlot())
        for ((text, expected) in listOf("Восемьсот граммов" to 0.8, "1250 г" to 1.25)) {
            val next = draft(text, sale) as ParsedCommand.AddSale
            assertNull(next.missingSlot())
            assertEquals(expected, next.count!!, 0.0)
            assertEquals(Suffix.KILOGRAM, next.suffix)
            assertEquals(950.0, next.pricePerUnit!!, 0.0)
        }
    }

    @Test fun calendarAndForeignCurrencyNeedExplicitCorrections() {
        for (text in listOf("Получила 2 кг сыра 29 февраля 2026", "Внеси 3 кг сыра 31.04.2026")) {
            val item = draft(text)
            assertEquals(MissingSlot.DATE, item.missingSlot())
            val fixed = draft("Вчера", item) as ParsedCommand.AddProduction
            assertEquals(ctx.today.minusDays(1), fixed.date)
            assertNull(fixed.missingSlot())
        }
        val foreign = draft("Купил 4 кг крупы по 60 евро за килограмм")
        assertEquals(MissingSlot.CURRENCY, foreign.missingSlot())
    }
}

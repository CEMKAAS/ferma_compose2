package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DialogueStateTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(KnownProduct("Сыр", Suffix.KILOGRAM),
            KnownProduct("Молоко", Suffix.LITERS), KnownProduct("Молоко", Suffix.LITERS, true)),
        today = LocalDate.of(2026, 11, 28)
    )
    private fun say(text: String, previous: Turn? = null) = nlu.turn(text, ctx, previous?.next ?: Dialogue())

    @Test fun changingOperationRequiresChoiceEvenAfterNo() {
        val first = say("Продал 2 кг сыра за 600")
        val response = say("Нет, купил 3 кг сыра за 900", first)
        assertEquals("pending_action", (response.command as ParsedCommand.Clarify).field)
        assertEquals(first.command, response.next.write)
        for (text in listOf("Нет, заплатил 900 за 3 кг сыра", "Нет, потратила 150 рублей на сыр",
            "Нет, приобрёл 5 кг сыра за 500", "Нет, собрал 2 кг сыра")) {
            val alternate = say(text, first)
            assertEquals(text, "pending_action", (alternate.command as ParsedCommand.Clarify).field)
            assertEquals(first.command, alternate.next.write)
        }
        val cancelled = say("Нет, убери её", response)
        assertEquals(ParsedCommand.Cancel, cancelled.command)
        assertNull(say("Да", cancelled).next.write)
    }

    @Test fun noDetachedEditOrMultipleItemsCanBecomeAWrite() {
        for (text in listOf("Исправь вес на 3 кг сыра", "Внеси 2 кг сыра, 4 л молока",
            "Нет, запиши 5 литров молока", "Собрал 1 кг сыра и 2 кг сыра")) {
            assertFalse(text, say(text).command is ParsedCommand.Write)
        }
    }

    @Test fun invalidCalendarDayCannotBecomePriceOrQuantity() {
        val draft = say("Продал 2 кг сыра 31 февраля")
        assertEquals(MissingSlot.DATE, draft.next.write?.missingSlot())
        val corrected = say("Вчера", draft).command as ParsedCommand.AddSale
        assertNull(corrected.priceTotal)
        assertEquals(MissingSlot.PRICE, corrected.missingSlot())
        val noWeight = say("Вчера", say("Продал сыр по 200 31 февраля")).command as ParsedCommand.AddSale
        assertNull(noWeight.count)
        val first = say("Продал сыр 1 кг по 500")
        for (badDate in listOf("Исправь дату на завтра", "Измени дату на 31 февраля", "Поправь дату на 31 февраля 2026")) {
            val invalid = say(badDate, first)
            assertEquals(MissingSlot.DATE, invalid.next.write?.missingSlot())
            val fixed = say("Вчера", invalid)
            assertEquals((first.command as ParsedCommand.AddSale).copy(date = ctx.today.minusDays(1)), fixed.command)
        }
    }

    @Test fun amountAndScaleNeverSilentlyChangeAnotherField() {
        val first = say("Продал 3 кг сыра по 300")
        val total = say("Уточнение, общий итог 750", first).command as ParsedCommand.AddSale
        assertEquals(3.0, total.count!!, 0.0)
        assertEquals(750.0, total.priceTotal!!, 0.0)
        assertNull(total.pricePerUnit)
        assertFalse(say("Продал 1/2 кг сыра по 900 рублей").command is ParsedCommand.Write)
        assertEquals(1500.0, (say("Продал 1 500 кг сыра по 2 рубля").command as ParsedCommand.AddSale).count!!, 0.0)
        assertEquals(1500.0, tokenizeRu("1 500 яиц").first().number!!, 0.0)
    }

    @Test fun unknownBuyerCorrectionNeedsClarification() {
        val first = say("Продал 2 кг сыра за 500 Иванову")
        val question = say("Измени покупателя на Васю", first).next.write as ParsedCommand.AddSale
        assertEquals(MissingSlot.BUYER, question.missingSlot())
        assertEquals("Иванов", question.buyer)
        assertEquals(500.0, question.priceTotal!!, 0.0)
    }

    @Test fun analysisFollowUpLeavesSaleIntact() {
        val first = say("Продал 2 кг сыра за 600")
        val question = say("Покажи запасы молока", first)
        assertEquals("product_id", question.next.question?.field)
        val response = say("Покупного", question)
        assertEquals(ProductOrigin.EXPENSES, (response.command as ParsedCommand.Analysis).selectedProduct?.origin)
        assertEquals(first.command, response.next.write)
        assertNull(response.next.question)
        assertNull(say("Отмени", response).next.write)
    }
}

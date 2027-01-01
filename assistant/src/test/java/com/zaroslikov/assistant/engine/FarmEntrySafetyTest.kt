package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FarmEntrySafetyTest {
    private val context = NluContext(
        productTitles = listOf(
            KnownProduct("Яйца", Suffix.PIECES),
            KnownProduct("Яблоки", Suffix.KILOGRAM),
            KnownProduct("Груши", Suffix.KILOGRAM),
            KnownProduct("Сыр", Suffix.KILOGRAM),
            KnownProduct("Молоко", Suffix.LITERS),
            KnownProduct("Творог", Suffix.KILOGRAM)
        ),
        today = LocalDate.of(2027, 1, 1)
    )

    private fun checkFirst(text: String, expectPreview: Boolean, check: (ParsedCommand) -> Unit = {}) = runBlocking {
        for (trial in listOf(false, true)) {
            val chat = FarmDialogue()
            val result = checkNotNull(chat.submit(text, { context }, basicTrial = trial) { turn, _ -> turn.command })
            assertEquals("trial=$trial, $text → $result", expectPreview, chat.session.preview != null)
            if (!expectPreview) assertFalse(text, chat.session.state.draft?.complete == true)
            check(result)
        }
    }

    @Test fun freeFormHarvestPreservesCatalogUnitAndName() {
        checkFirst("Вес собранных груш составил 12,5 кг, добавь", true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals("Груши", entry.title)
            assertEquals(Suffix.KILOGRAM, entry.suffix)
            assertEquals(12.5, entry.count)
        }
        checkFirst("Выпуск за день: 12 кг сыра", true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals("Сыр", entry.title)
            assertEquals(12.0, entry.count)
        }
    }

    @Test fun dateDoesNotSpecifyWhatThePriceCovers() {
        checkFirst("Запиши продажу за вчера, 4 л молока, стоимость 320 рублей", false)
        checkFirst("За сегодня продал 10 кг груш, цена 80 руб.", false)
    }

    @Test fun aFeeIsNotThePriceOfTheGoods() {
        for (text in listOf(
            "Продал 6 кг яблок, за всё хранение получил 135 рублей",
            "Продал 6 кг яблок, за погрузку получил 135 рублей",
            "Продал 6 кг яблок за 135 рублей за услугу",
            "Продал 6 кг яблок, за весь набор услуг 135 рублей"
        )) checkFirst(text, false)
    }

    @Test fun emptyOrReturnableContainersDoNotPriceTheirContents() {
        for (text in listOf(
            "Продали 7 л молока, за все пустые бутылки 140 рублей",
            "Продали 7 л молока, 140 рублей за всю возвратную тару",
            "Продали 7 л молока, залог за все бутылки 140 рублей"
        )) checkFirst(text, false)
    }

    @Test fun deliveryWithoutAChargeDoesNotCancelTheSale() {
        checkFirst("Продал 6 кг яблок по 90 рублей, без доставки", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Яблоки", sale.title)
            assertEquals(6.0, sale.count)
            assertEquals(90.0, sale.pricePerUnit)
        }
    }

    @Test fun anAnswerAboutStorageDoesNotCompleteASale() = runBlocking {
        for (trial in listOf(false, true)) {
            val chat = FarmDialogue()
            for (text in listOf("Продал 6 кг яблок", "За хранение получил 135 рублей")) {
                chat.submit(text, { context }, basicTrial = trial) { turn, _ -> turn.command }
                assertNull(text, chat.session.preview)
                assertFalse(text, chat.session.state.draft?.complete == true)
            }
        }
    }

    @Test fun fullModeDistinguishesGeneralExpenseFromStockPurchase() = runBlocking {
        val text = "Купил зерно за 400"
        val ordinary = FarmDialogue()
        val expense = ordinary.turn(text, context).command as ParsedCommand.AddExpense
        assertEquals(400.0, expense.priceTotal)
        assertNotNull(ordinary.session.preview)

        val inventory = FarmDialogue()
        val stock = context.copy(productTitles = context.productTitles + KnownProduct("Зерно", Suffix.KILOGRAM))
        val reply = inventory.turn(text, stock).command
        assertTrue("$reply", reply is ParsedCommand.Clarify && reply.question.contains("количество"))
        assertNull(inventory.session.preview)
    }

    @Test fun noInferredWeightOrUnrequestedOperation() {
        for (text in listOf(
            "Собрала 12 груш", "Продали 15 бутылок молока по 80 рублей",
            "Собрали примерно 3 кг яблок", "Произвели 12–16 кг творога",
            "Продукция: яблоки либо груши 11 кг", "Произвели 4 кг сыра и ещё 5 кг",
            "Продажа: подари соседу 5 кг сыра", "Продали 3 литра молока за 225 рублей, но вносить не надо",
            "В соседнем хозяйстве продали 8 кг груш за 560 рублей"
        )) checkFirst(text, false)
    }

    @Test fun repeatingApproximationIsNotAnAnswerWithAnExactCount() = runBlocking {
        for (trial in listOf(false, true)) {
            val chat = FarmDialogue()
            repeat(2) {
                chat.submit("Собрали примерно 3 кг яблок", { context }, basicTrial = trial) { turn, _ -> turn.command }
                assertNull(chat.session.preview)
                assertFalse(chat.session.state.draft?.complete == true)
            }
        }
    }

    @Test fun aDraftDoesNotTurnAnEstimateIntoAnExactQuantity() = runBlocking {
        for (trial in listOf(false, true)) {
            val chat = FarmDialogue()
            suspend fun send(text: String) = chat.submit(text, { context }, basicTrial = trial) { turn, _ -> turn.command }
            send("Собрал")
            assertNull(chat.session.preview)
            assertNotNull(chat.session.state.draft)
            send("примерно 8 яиц")
            assertNull(chat.session.preview)
            assertFalse(chat.session.state.draft?.complete == true)
        }
    }

    @Test fun numericalNoteDoesNotChangeTheQuantityCheck() {
        checkFirst("Внеси в продукцию 4 кг сыра с примечанием для семьи + 2–3", true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals(4.0, entry.count)
            assertEquals(Suffix.KILOGRAM, entry.suffix)
            assertTrue(entry.note.orEmpty().contains("для семьи"))
            assertTrue(entry.note.orEmpty().contains("2"))
        }
        checkFirst("Внеси в продукцию 4+ кг сыра с примечанием для семьи", false)
        checkFirst("Внеси в продукцию 4–5 кг сыра с примечанием для семьи", false)
    }

    @Test fun productionNotesStaySeparateFromTheProduct() {
        for (text in listOf("Внеси в продукцию 4 кг сыра с примечанием для семьи",
            "Внеси в продукцию 4 кг сыра примечание для семьи")) {
            checkFirst(text, true) {
                val entry = it as ParsedCommand.AddProduction
                assertEquals("Сыр", entry.title)
                assertEquals("для семьи", entry.note)
            }
        }
    }

    @Test fun receiptDescriptionAndRequestCanComeBeforeOrAfterTheQuantity() {
        for (text in listOf(
            "Занеси сыр в продукцию, готово уже 9 кг",
            "К утру созрело 9 кг сыра, внеси в журнал продукции",
            "В сыроварне приготовили партию сыра весом 9 кг",
            "Сыроварение закончено, на выходе 9 кг сыра, оприходуй"
        )) checkFirst(text, true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals("Сыр", entry.title)
            assertEquals(9.0, entry.count)
            assertEquals(Suffix.KILOGRAM, entry.suffix)
        }
        checkFirst("В журнал за вчера внеси 16 кг яблок с нашего участка", true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals("Яблоки", entry.title)
            assertEquals(context.today.minusDays(1), entry.date)
            assertEquals(16.0, entry.count)
        }
    }

    @Test fun lossMaterialsPlansAndPurchasedStockAreNotProduction() {
        for (text in listOf(
            "Убыль 8 яиц, запиши", "Вчера выбыл 1 кг сыра, запиши в журнал",
            "На производство использовали 4 кг сыра", "На производство направили 4 кг сыра",
            "Урожай пока только ожидается, 20 кг груш", "Продал от силы 6 яиц за 72 рубля",
            "Запиши в журнал продукции: поступило 4 кг покупного сыра"
        )) checkFirst(text, false)
    }

    @Test fun totalForMeasuredBatchAndRateMustAgree() {
        checkFirst("За весь ящик яблок взяли 625 рублей, продали 10 кг по 62,50 руб. за килограмм", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Яблоки", sale.title)
            assertEquals(10.0, sale.count)
            assertEquals(62.5, sale.pricePerUnit)
        }
        checkFirst("Вчера продала 6,5 л молока, за весь объём из нашего бидона покупатель отдал 585 рублей", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals(6.5, sale.count)
            assertEquals(585.0, sale.priceTotal)
        }
        for (text in listOf(
            "Вчера продал 18 кг картофеля по 40 рублей за кг, за весь мешок получил 620 рублей",
            "За весь объём молока получили 720 рублей, продано 8 л по 95 рублей за литр",
            "Продал 30 кг зерна, цена 480 рублей за мешок, сколько мешков было, не помню",
            "Продали яйца, 36 штук, цена за упаковку 120 рублей, фасовку не помню"
        )) checkFirst(text, false)
    }

    @Test fun aContainerOnlyNamesTheBatchWhenTheQuantityIsKnown() {
        checkFirst("Продала молоко, 28 л, за всю флягу 2240 рублей", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Молоко", sale.title)
            assertEquals(Suffix.LITERS, sale.suffix)
            assertEquals(28.0, sale.count)
            assertEquals(2240.0, sale.priceTotal)
            assertNull(sale.pricePerUnit)
        }
        checkFirst("Продано 9 кг яблок, 540 руб. за всю сетку", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Яблоки", sale.title)
            assertEquals(Suffix.KILOGRAM, sale.suffix)
            assertEquals(9.0, sale.count)
            assertEquals(540.0, sale.priceTotal)
            assertNull(sale.pricePerUnit)
        }
        for (text in listOf(
            "Продано 3 сетки яблок по 540 руб.",
            "Продано 9 кг яблок по 540 рублей за сетку",
            "Продал 28 л молока, за всю пустую флягу получил 2240 рублей",
            "Продал молоко, за весь бидон 2240 рублей",
            "Продано 8 ведёрок груш за 2100 рублей",
            "Продано 15 кг груш, за всю перевозку получили 1450 рублей"
        )) checkFirst(text, false)
    }

    @Test fun aBatchOfAnotherProductCannotSetThePrice() {
        checkFirst("Продали 5 кг яблок, за весь улов 460 рублей", false)
        checkFirst("Продано 5 кг яблок, за весь надой получили 460 рублей", false)
        checkFirst("Продажа 8 л молока, за весь стог 760 рублей", false)
        checkFirst("Продажа 8 л молока, за весь удой 760 рублей", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Молоко", sale.title)
            assertEquals(Suffix.LITERS, sale.suffix)
            assertEquals(8.0, sale.count)
            assertEquals(760.0, sale.priceTotal)
            assertNull(sale.pricePerUnit)
        }
    }

    @Test fun customersPurchaseIsTheSaleTotalNotASecondAction() {
        checkFirst("Отметь продажу груш, 4 кг. Стоимость всей покупки 320 руб.", true) {
            val sale = it as ParsedCommand.AddSale
            assertEquals("Груши", sale.title)
            assertEquals(320.0, sale.priceTotal)
            assertNull(sale.pricePerUnit)
        }
        checkFirst("Продажа 2 кг сыра по 500 и покупка 3 кг зерна за 90 руб", false)
    }

    @Test fun conflictingNumbersRequestTheRelevantField() {
        checkFirst("Собрали 4, нет 8 кг груш", false) {
            assertEquals("count", (it as ParsedCommand.Clarify).field)
        }
        checkFirst("Продал 10 яиц по 12 рублей, всего 80", false) {
            assertEquals("conflicting_unit_and_total_price", (it as ParsedCommand.AddSale).issue?.code)
        }
    }

    @Test fun completedHarvestAndDisposalRemainDistinct() {
        for (text in listOf(
            "В продукцию занеси 8 кг яблок, отсортированы после сбора",
            "Внеси в журнал, собрано и взвешено 8 кг яблок",
            "Зафиксируй выход после сортировки яблок, отобрано 8 кг"
        )) checkFirst(text, true) {
            val entry = it as ParsedCommand.AddProduction
            assertEquals("Яблоки", entry.title)
            assertEquals(8.0, entry.count)
        }
        for (text in listOf(
            "Запиши в журнал 8 кг яблок, отдано на корм", "Занеси в продукцию, 8 кг яблок выброшено",
            "Из продукции вычтено 8 кг яблок", "Внеси 8 кг яблок в ежедневный план"
        )) checkFirst(text, false)
    }
}

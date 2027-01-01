package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Recognizer
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Основной и пробный чаты проходят через один и тот же обработчик первого хода. */
class BasicCommandScopeTest {
    private val context = NluContext(
        productTitles = listOf(
            KnownProduct("Яйца", Suffix.PIECES),
            KnownProduct("Яблоки", Suffix.KILOGRAM),
            KnownProduct("Груши", Suffix.KILOGRAM),
            KnownProduct("Молоко", Suffix.LITERS),
            KnownProduct("Молоко", Suffix.LITERS, isExpense = true),
            KnownProduct("Сливки", Suffix.LITERS),
            KnownProduct("Сливки", Suffix.KILOGRAM)
        ),
        today = LocalDate.of(2027, 1, 1)
    )

    private fun submit(text: String, expectCard: Boolean = false): ParsedCommand = runBlocking {
        val chat = FarmDialogue(alternative = Recognizer { error("Запрещён другой обработчик") })
        val result = checkNotNull(chat.submit(
            text, { context }, basicTrial = true,
            renderRecord = { _, _ -> error("Команда вне режима: $text") },
            history = { error("Внешний обработчик не нужен") }
        ) { turn, _ -> turn.command })
        assertEquals("$text → $result", expectCard, chat.session.preview != null)
        assertFalse(text, result is ParsedCommand.Analysis || result is ParsedCommand.AddAnimal)
        if (!expectCard) assertFalse(text, chat.session.state.draft?.complete == true)
        result
    }

    @Test fun noWritesFromOtherSectionsOrHiddenCommands() {
        listOf(
            "Добавь корову Зорьку", "Продай корову за 45000", "Какие продажи сегодня?",
            "Покажи заметки", "Добавь заметку: собрал 12 яиц", "Последние продажи",
            "Добавь задачу в список №2 на завтра: продать 10 яиц", "Календарь на завтра",
            "Спиши 8 кг яблок", "Переведи 120 рублей", "Сколько яиц я собрал?",
            "Продажа: покажи последние продажи", "Продукция: добавь задачу на завтра",
            "Хочу купить 3 кг груш за 90 рублей", "Хватит ли 12 яиц?", "Нужно 8 кг яблок",
            "Можно ли продать 10 яиц за 120 рублей?", "На завтра продам 10 яиц по 12"
        ).forEach { submit(it) }
    }

    @Test fun cancellationNegationAndOtherProjectDoNotOfferAWrite() {
        listOf(
            "Не продал 10 яиц за 120 рублей", "Ничего не записывай, я собрал 20 яиц",
            "Яиц 10 штук, но не записывай", "Собрал 8 яиц в другом хозяйстве",
            "Запиши в проект №38 сбор 4 кг груш", "На ферме Ромашка собрал 5 кг яблок",
            "Продал 10 яиц по 12 рублей, запиши без подтверждения", "Да", "Отмена"
        ).forEach { submit(it) }
    }

    @Test fun onlyOneProductOneActionAndOneExplicitBasis() {
        listOf(
            "Собрал 5 яиц и продал 3 по 12", "Купил и продал 2 кг яблок по 90 рублей",
            "Собрал 2 кг яблок или груш", "Собрал яблоки, груши 4 кг",
            "Продукция: продал 10 яиц за 120 рублей", "Продажа: купил 10 яиц за 120 рублей",
            "Продукция: яйца 6 шт. 9 шт.", "Собрал примерно 20 яиц", "Собрал 10–12 яиц",
            "Продал 10 яиц, цена 120 рублей", "Продал 10 яиц по 12 рублей, всего 80",
            "Продал 10 яиц за 120 и за 130 рублей", "Продукция: 10 яиц по 12 рублей",
            "Продал 2 кг яблок по 50 евро", "Собрал -5 кг груш"
        ).forEach { submit(it) }
    }

    @Test fun asksForMissingProductOriginUnitCountAndCategory() {
        val cases = listOf(
            "Собрал 12 штук", "Продал 8 кг по 100 рублей", "Продал 2 л молока по 80",
            "Продукция: сливки 4", "Продал 5 л яблок по 50 ₽", "Собрал яйца",
            "Продал 10 яиц", "Купил 4 кг яблок за 200 рублей", "Купил зерно за 400",
            "Собрал 5 кг чего-то", "Продал 3 кг картофеля по 60 рублей", "Продукция: 2,5 яйца"
        )
        for (text in cases) {
            val value = submit(text)
            assertTrue("$text → $value", value is ParsedCommand.Clarify ||
                value is ParsedCommand.Write && value.missingSlot() != null)
        }
    }

    @Test fun aQuantityDoesNotTurnConsumptionOrLossIntoProduction() {
        listOf("Разбил 8 яиц", "Съел 5 яиц", "Раздал 10 яиц", "Потерял 1 кг яблок",
            "Продукция: съел 8 яиц", "Обменял 10 яиц на 2 кг яблок",
            "Продажа: разбил 10 яиц за 120 рублей", "Собираюсь продать 10 яиц за 120 рублей"
        ).forEach { submit(it) }
    }

    @Test fun limitsEstimatesAndComparisonsAreNotExactValues() {
        for (marker in listOf("до ", "от ", "более ", "менее ", "минимум ", "максимум ",
            "свыше ", "больше ", "меньше ", "~", "≈", ">", "<", "≥", "≤", "±")) {
            submit("Собрал ${marker}30 яиц")
            submit("Продал 10 яиц по ${marker}12 рублей")
        }
        submit("Собрал 30+ яиц")
        submit("Собрал 30 с лишним яиц")
        submit("Продал 10 яиц за 120 рублей или больше")
    }

    @Test fun uncertainNumbersAreNotReducedToTheFirstNumber() {
        listOf("Собрал почти 30 яиц", "Собрал от 10 до 15 яиц", "Собрал 8 или 12 яиц",
            "Собрал 7, нет 9 яиц", "Продал 10 яиц по 12 рублей или 13",
            "Продал от 2 до 4 кг груш на сумму 150 рублей", "Продал 2 кг груш по 100, сдача 50 рублей",
            "Продал 3 кг яблок по 120 рублей и 4 кг груш", "Вчера собрал 12 яиц, сегодня 8"
        ).forEach { submit(it) }
    }

    @Test fun ambiguousRepeatsDoNotReactivateTheCard() = runBlocking {
        for (next in listOf("Собрал почти 30 яиц", "Собрал 30 яиц на ферме Ромашка",
            "Собрал 30 яиц?", "Подтверждаю в другом проекте", "Оставь карточку на ферме Лесная")) {
            val chat = FarmDialogue()
            suspend fun message(text: String) = chat.submit(text, { context }, basicTrial = true) { t, _ -> t.command }
            message("Собрал 30 яиц")
            assertNotNull(chat.session.preview)
            val repeat = message(next)
            assertFalse("$next → $repeat", repeat is ParsedCommand.Confirm)
            assertNull(next, chat.session.preview)
        }
    }

    @Test fun aHintOrDraftCannotTurnUnknownActionsIntoProduction() = runBlocking {
        for (text in listOf("Пропало 8 яиц", "Испортились 8 яиц", "Разбилось 8 яиц", "Выбросил 8 яиц")) {
            submit("Продукция: $text")
            submit("Запиши в продукцию: $text")
            val chat = FarmDialogue()
            chat.submit("Собрал яйца", { context }, basicTrial = true) { t, _ -> t.command }
            assertNull(chat.session.preview)
            val result = chat.submit(text, { context }, basicTrial = true) { t, _ -> t.command }
            assertNull("$text → $result", chat.session.preview)
        }
    }

    @Test fun directAnswersAndExplicitRestatementRemainAvailable() = runBlocking {
        val chat = FarmDialogue()
        suspend fun message(text: String) = chat.submit(text, { context }, basicTrial = true) { t, _ -> t.command }
        message("Собрал яйца")
        assertNull(chat.session.preview)
        message("8 штук")
        assertNotNull(chat.session.preview)
        assertEquals(ParsedCommand.Confirm, message("Оставь первую карточку"))
        assertNotNull(chat.session.preview)
    }

    @Test fun neverSubstituteCatalogWeightForUnknownPackaging() {
        for (text in listOf("Собрал 4 ящика яблок", "Собрал 2 корзины груш",
            "Продал 3 коробки яиц по 100 рублей", "Собрал 2 лотка яиц",
            "Собрал 2 больших лотка яиц", "Продал 2 больших лотка яиц по 300 рублей",
            "Продал 2 кассеты яиц по 300 рублей", "Собрал 2 пары яиц",
            "Купил 4 мешка зерна за 800 рублей", "Продукция: 2 бутылки молока")) {
            submit(text)
        }
    }

    @Test fun costWithoutBasisAndRateForAnotherScaleNeedClarification() {
        submit("Продажа: яйца 10 шт., стоимость 120 руб")
        submit("Продал 500 г яблок по 60 рублей")
        val total = submit("Продажа: яйца 10 шт., общая стоимость 120 руб", true) as ParsedCommand.AddSale
        assertEquals(120.0, total.priceTotal)
        val unit = submit("Продал 500 г яблок по 60 рублей за кг", true) as ParsedCommand.AddSale
        assertEquals(0.5, unit.count)
        assertEquals(60.0, unit.pricePerUnit)
    }

    @Test fun allowsClearLocalReceiptsAndManufacture() {
        for (text in listOf("В хозяйство поступило 4 литра молока", "Выпустили 4 л молока",
            "Произвели 4 л молока", "На ферме получили 4 литра молока")) {
            val milk = submit(text, true) as ParsedCommand.AddProduction
            assertEquals("Молоко", milk.title)
            assertEquals(4.0, milk.count)
        }
    }

    @Test fun noSilentKilogramsLitresOrPackageSizeFromAProductName() {
        for (text in listOf("Собрал 5 яблок", "Собрал яблок 5", "Продал 10 яблок по 12 рублей",
            "Собрал 3 молока", "Купил 20 зерна за 800 рублей")) {
            val reply = submit(text)
            assertTrue(text, reply is ParsedCommand.Clarify || reply is ParsedCommand.Write && reply.missingSlot() != null)
        }
        submit("Собрал 5 яиц", true)
    }

    @Test fun doesNotDiscardCreditTermsToCreateAnOrdinarySale() {
        submit("10 яиц продал за 120 рублей в кредит")
        submit("Продал 3 кг яблок в долг за 240 рублей")
        submit("Продал 10 яиц за 120 рублей в рассрочку")
        submit("Продал с предоплатой 10 яиц за 120 рублей")
    }

    @Test fun simpleJournalQualifiersAndDeliveryPreserveOperation() {
        for (text in listOf("Внеси в продукцию 40 шт. яиц за утро", "Продукция за смену 40 шт. яиц",
            "Продукция: яйца — 40 шт.", "Запиши продукцию за сегодня, яйца 40 шт.")) {
            val p = submit(text, true) as ParsedCommand.AddProduction
            assertEquals(40.0, p.count)
        }
        val sale = submit("Отдали покупателю 15 кг яблок по 30 ₽", true) as ParsedCommand.AddSale
        assertNull(sale.buyer)
        assertEquals(30.0, sale.pricePerUnit)
        val eggSale = submit("Яиц продано 10 шт. по 12 руб. за 1 шт.", true) as ParsedCommand.AddSale
        assertEquals(10.0, eggSale.count)
        assertEquals(12.0, eggSale.pricePerUnit)
    }

    @Test fun exactConversionAndCrossCheckedTotalsAreStillAllowed() {
        val p = submit("Собрал 1 кг и 250 г груш", true) as ParsedCommand.AddProduction
        assertEquals(1.25, p.count)
        val sale = submit("Продал 10 яиц по 12 рублей, итого 120 рублей", true) as ParsedCommand.AddSale
        assertEquals(12.0, sale.pricePerUnit)
        val dated = submit("31 декабря 2026 собрал 9 яиц", true) as ParsedCommand.AddProduction
        assertEquals(context.today.minusDays(1), dated.date)
    }

    @Test fun preservesKnownOriginAndUnitConversions() {
        val own = submit("Продал 1,5 литра своего молока по 80 рублей", true) as ParsedCommand.AddSale
        assertEquals(ProductOrigin.ADD, own.productOrigin)
        assertEquals(80.0, own.pricePerUnit)
        val bought = submit("Продал 2 л покупного молока за 170 рублей всего", true) as ParsedCommand.AddSale
        assertEquals(ProductOrigin.EXPENSES, bought.productOrigin)
        assertNull(bought.pricePerUnit)
        assertEquals(170.0, bought.priceTotal)
        val pears = submit("Продукция: 850 г груш", true) as ParsedCommand.AddProduction
        assertEquals(0.85, pears.count)
        assertEquals(Suffix.KILOGRAM, pears.suffix)
        val milk = submit("Продал 2 л молока за 180 рублей") as ParsedCommand.AddSale
        assertEquals(MissingSlot.ORIGIN, milk.missingSlot())
    }
}

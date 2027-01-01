package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FarmEntryIntentTest {
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Груши", Suffix.KILOGRAM), KnownProduct("Яйца", Suffix.PIECES),
            KnownProduct("Творог", Suffix.KILOGRAM), KnownProduct("Сыр", Suffix.KILOGRAM),
            KnownProduct("Морковь", Suffix.KILOGRAM), KnownProduct("Огурцы", Suffix.KILOGRAM),
            KnownProduct("Картофель", Suffix.KILOGRAM), KnownProduct("Яблоки", Suffix.KILOGRAM)
        ),
        today = LocalDate.of(2027, 1, 1)
    )
    private fun parse(text: String) = AssistantNlu().parse(text, ctx)

    @Test fun digitRepeatMustNotBecomeThousandsInTheTotal() {
        val source = "Продал 12 яиц, за все двенадцать 180 рублей"
        val nlu = AssistantNlu()
        val draft = nlu.turn(source.substringBefore(','), ctx, Dialogue()).next
        assertTrue(draft.write is ParsedCommand.AddSale)
        for (separator in listOf(" ", ", ", ": ", ":", "; ", " = ", " (", ". ")) {
            val text = source.replace("двенадцать ", "12$separator")
            val cmd = parse(text)
            assertTrue("$text → $cmd", cmd is ParsedCommand.Clarify)
            val answer = nlu.turn(text.substringAfter(", "), ctx, draft)
            assertTrue("$text → ${answer.command}", answer.command is ParsedCommand.Clarify)
            assertEquals(draft.write, answer.next.write)
        }
        for ((amount, total) in listOf("1 180" to 1180.0, "12180" to 12180.0, "180" to 180.0)) {
            val text = source.replace("двенадцать 180", amount)
            val cmd = parse(text) as ParsedCommand.AddSale
            assertNull(cmd.missingSlot())
            assertEquals(total, cmd.priceTotal!!, 0.0)
            val answer = nlu.turn(text.substringAfter(", "), ctx, draft).command as ParsedCommand.AddSale
            assertEquals(total, answer.priceTotal!!, 0.0)
        }
    }

    @Test fun wholeBatchMayRepeatTheExactQuantity() {
        for ((text, expected) in listOf(
            "Продал 12 яиц, за все двенадцать 180 рублей" to 180.0,
            "Продала 12 штук яиц, 180 ₽ за все двенадцать" to 180.0,
            "Продала 12 штук яиц, 180 ₽ за все 12 штук" to 180.0,
            "Продали 5 кг яблок, за все пять килограмм 400 руб." to 400.0
        )) {
            val cmd = parse(text)
            assertTrue("$text → $cmd", cmd is ParsedCommand.AddSale)
            cmd as ParsedCommand.AddSale
            assertNull(text, cmd.missingSlot())
            assertEquals(text, expected, cmd.priceTotal!!, 0.0)
            assertNull(text, cmd.pricePerUnit)
            for (trial in listOf(false, true)) {
                assertEquals(text, cmd, checkedFarmCommand(text, cmd, ctx, Dialogue(), trial))
            }
        }
    }

    @Test fun normalizationRequiresOneExactBatchAndOnePayment() {
        val text = "Продала 12 штук яиц, 180 ₽ за все 12 штук"
        val tokens = tokenizeRu(text)
        assertEquals(tokens.dropLast(2), tokens.withoutRepeatedSaleQuantity(text, ctx))
        val dated = listOf(Token("вчера"), Token("мы")) + tokens.drop(1).take(3) + tokens.first()
        val reordered = dated + tokens.takeLast(4) + tokens.subList(4, 6)
        assertEquals(dated + tokens.subList(6, 8) + tokens.subList(4, 6),
            reordered.withoutRepeatedSaleQuantity(text, ctx))
        val repeat = tokens.lastIndex - 1
        val changed = listOf(
            repeat to Token("13", 13.0), repeat to tokens[repeat].copy(precisionLost = true),
            repeat to Token("-12", -12.0), tokens.lastIndex to Token("кг"),
            tokens.lastIndex to Token("коробок"), tokens.lastIndex to Token("груш"),
            0 to Token("купила"), 2 to Token("литров"), 2 to Token("дюжин"),
            5 to Token("штук"), 6 to Token("по"), 7 to Token("примерно")
        )
        for ((i, token) in changed) {
            val input = tokens.toMutableList().apply { set(i, token) }
            assertSame(input, input.withoutRepeatedSaleQuantity(text, ctx))
        }
        for (extra in listOf(Token("продала"), Token("груш"), Token("12", 12.0), Token("вчера"))) {
            val input = tokens.dropLast(1) + extra + tokens.last()
            assertSame(input, input.withoutRepeatedSaleQuantity(text, ctx))
        }
    }

    @Test fun productionActionIsDifferentFromDescribingAnItemOrReceivingMoney() {
        for (text in listOf(
            "Сыр приготовили к обеду, запиши в производство 4,25 килограмма",
            "Овёс с нашей делянки обмолотили, запиши за сегодня 93 кг после очистки",
            "Сено с ближнего покоса уже высушили и взвесили, занеси в продукцию 82 кг",
            "За утро получили 7 л сливок",
            "Изготовили и сразу продали 4 кг сыра за 2400 рублей"
        )) assertTrue(text, IntentWords.hasProductionAction(tokenizeRu(text)))
        for (text in listOf(
            "Яблоки, собранные утром: 9 кг",
            "Получили 510 руб. за проданные 3 л сливок",
            "За всю партию яиц из утреннего сбора выручили 390 рублей, продали 30 штук",
            "Вчера продано молоко по 100 ₽ за литр, за весь объём в 5,5 л покупатель заплатил 550 ₽"
        )) assertFalse(text, IntentWords.hasProductionAction(tokenizeRu(text)))
    }

    @Test fun recordedBatchCanHaveASeparateQuantity() {
        for ((text, expected) in listOf(
            "Из дальнего курятника принесли яйца, внеси в журнал утренний сбор — 32 штуки" to 32.0,
            "Творог у нас уже отвесили, запиши выход готовой партии — 3,8 кг" to 3.8,
            "С грядки у забора выдернули морковь, запиши чистый вес урожая — 17 кг" to 17.0,
            "Внеси в журнал выход сыра из последней варки — получилось 850 г" to 0.85,
            "5,6 кг огурцов собрали за утренний обход теплицы, добавь эту партию в продукцию" to 5.6
        )) {
            val cmd = parse(text)
            assertTrue("$text → $cmd", cmd is ParsedCommand.AddProduction)
            cmd as ParsedCommand.AddProduction
            assertNull(text, cmd.missingSlot())
            assertEquals(text, expected, cmd.count!!, 0.0)
        }
    }

    @Test fun productionStatementWithDeliveryOrExplicitRecordRequest() {
        for (text in listOf(
            "Поступление на склад своего урожая, яблоки 9 кг",
            "Запиши сколько собрали. Яблоки 9 кг",
            "Сорвано за утро 9 кг яблок"
        )) assertTrue(text, parse(text) is ParsedCommand.AddProduction)
    }

    @Test fun receivingPaymentBelongsToSaleButMakingGoodsIsAnotherAction() {
        for (text in listOf(
            "Продали за вчера 3 кг творога. Нам заплатили в общей сложности 120 рублей",
            "С продажи 3 кг творога получили в кассу 120 руб."
        )) assertTrue(text, parse(text) is ParsedCommand.AddSale)
        for (text in listOf(
            "Изготовили 4 кг сыра, продали за 2400 рублей",
            "Изготовили и сразу продали 4 кг сыра за 2400 рублей",
            "Оприходуй 4 кг груш и сразу реализуй по 100 рублей"
        )) assertTrue(text, parse(text) is ParsedCommand.Clarify)
        assertFalse(parse("За сколько мне продать 25 кг груш по 100 рублей?") is ParsedCommand.Write)
        assertFalse(parse("Продукция: остаток 14 штук яиц на складе") is ParsedCommand.Write)
    }

    @Test fun productionDescriptionsWithAmount() {
        for ((text, expected) in listOf(
            "Итог сбора за сегодня — 13 кг груш" to 13.0,
            "Продукция за смену — 20 штук яиц" to 20.0,
            "Изготовлено творога — 6 кг" to 6.0,
            "На склад поступила своя продукция: 300 г сыра" to 0.3,
            "Принял на склад 18 кг своего картофеля, это урожай" to 18.0
        )) {
            val cmd = parse(text)
            assertTrue("$text → $cmd", cmd is ParsedCommand.AddProduction)
            cmd as ParsedCommand.AddProduction
            assertNull(text, cmd.missingSlot())
            assertEquals(text, expected, cmd.count!!, 0.0)
        }
    }

    @Test fun revenueWithExplicitSaleAndRecordRequest() {
        val cmd = parse("Выручка от продажи 24 яиц составила 312 ₽, занеси")
        assertTrue(cmd.toString(), cmd is ParsedCommand.AddSale)
        assertTrue(parse("выручка за прошлый месяц") is ParsedCommand.Analysis)
        assertFalse(parse("Какая выручка от продажи молока вчера?") is ParsedCommand.Write)
    }

    @Test fun singleUnitRateDoesNotAddASecondQuantity() {
        for (text in listOf(
            "Продали морковь, 7 кг по цене 46,50 руб. за 1 кг",
            "Продано за сегодня 6 кг картофеля. Цена одного килограмма 55 рублей"
        )) assertNull(text, guardTurn(text, tokenizeRu(text), edit = false))
        for (text in listOf(
            "Продал молоко 2 л по 90 и сливки 1 л по 150",
            "Произвели 4 кг сыра и ещё 5 кг",
            "Надоила 7 литров молока, продала за 500 рублей"
        )) assertTrue(text, guardTurn(text, tokenizeRu(text), edit = false) is ParsedCommand.Clarify)
    }
}

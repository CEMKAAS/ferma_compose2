package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SalePricingTest {
    private val context = NluContext(
        today = LocalDate.of(2027, 1, 1),
        productTitles = listOf(
            KnownProduct("Груши", Suffix.KILOGRAM), KnownProduct("Морковь", Suffix.KILOGRAM),
            KnownProduct("Творог", Suffix.KILOGRAM), KnownProduct("Яйца", Suffix.PIECES),
            KnownProduct("Сливки", Suffix.LITERS), KnownProduct("Молоко", Suffix.LITERS),
            KnownProduct("Яблоки", Suffix.KILOGRAM)
        )
    )

    private fun sale(text: String) = AssistantNlu().parse(text, context) as ParsedCommand.AddSale

    @Test fun containerNamesAreWholeWordsAndDoNotDefineAConversion() {
        for (word in listOf("флягу", "бидончиков", "вёдра", "бочек", "сетку", "сеточек", "ящичках",
            "кувшины", "крынку", "бункера", "тележку", "подносов", "гофролоток")) {
            val form = normalizeRu(word)
            assertTrue(word, form.isSalePackage())
            assertFalse(word, Units.isUnitWord(form))
        }
        for (word in listOf("баклажан", "банковский", "машинное", "сетчатый", "погрузка", "поддонник"))
            assertFalse(word, word.isSalePackage())
    }

    @Test fun priceGroupCannotReplaceTheQuantityInASaleOrCorrection() {
        val parser = AssistantNlu()
        val original = "Продал 12 яиц, за всю дюжину 180 рублей"
        val pending = sale(original).copy(count = 10.0, priceTotal = null)
        val correction = "Исправь сумму " + original.substringAfter(", ")
        for (result in listOf(
            parser.parse(original.replace("12", "10"), context),
            parser.parse("Продала 10 штук яиц, 180 ₽ за всю дюжину", context),
            parser.parse(correction, context, pending),
            parser.parse("Продали 5 кг яблок, за все литры 400 руб.", context)
        )) {
            assertTrue(result.toString(), result is ParsedCommand.Unsupported)
        }
        assertFalse(tokenizeRu("за все граммы").conflictingSaleGroup(5.0, Suffix.KILOGRAM))
    }

    @Test fun countGroupsCheckTheSoldPiecesWithoutRedefiningTheQuantity() {
        val dozen = tokenizeRu("за всю дюжину")
        assertFalse(dozen.conflictingSaleGroup(12.0, Suffix.PIECES))
        assertTrue(dozen.conflictingSaleGroup(10.0, Suffix.PIECES))
        assertTrue(dozen.conflictingSaleGroup(12.0, Suffix.KILOGRAM))
        assertTrue(tokenizeRu("за весь десяток").conflictingSaleGroup(12.0, Suffix.PIECES))
        assertFalse(tokenizeRu("за обе дюжины").conflictingSaleGroup(24.0, Suffix.PIECES))
        assertFalse(tokenizeRu("два десятка").conflictingSaleGroup(20.0, Suffix.PIECES))
    }

    @Test fun wholeGroupNeedsAnIndependentQuantityOnEitherSideOfTheAmount() {
        val quantity = tokenizeRu("12 штук")
        val amount = tokenizeRu("180 рублей")
        val emptyCatalog = context.copy(productTitles = emptyList())
        fun List<Token>.hasTotal(): Boolean {
            val index = indexOfFirst { it == amount.first() }
            return saleTotalAt(index, index + amount.size, rate = false, ctx = emptyCatalog)
        }
        for (label in listOf("за весь комплект", "за всю дюжину", "за все изделия",
            "стоимость всего набора", "стоимость всей группы", "за все позиции", "за всю часть")) {
            val group = tokenizeRu(label)
            assertTrue(label, (quantity + group + amount).hasTotal())
            assertTrue(label, (quantity + amount + group).hasTotal())
            assertFalse(label, (amount + group).hasTotal())
            assertFalse(label, group.saleSpansPeriod())
        }
        for (label in listOf("за комплект", "за каждую группу", "за весь набор услуг",
            "за весь час", "за всю перевозку", "за всю тарелку")) {
            val group = tokenizeRu(label)
            assertFalse(label, (quantity + group + amount).hasTotal())
            assertFalse(label, (quantity + amount + group).hasTotal())
        }
    }

    @Test fun oneAmountForTheWholeSaleMayComeBeforeOrAfterTheBatch() {
        for (text in listOf(
            "Продал 12 яиц, за всё сразу 180 рублей",
            "Продала 12 штук яиц, 180 ₽ за всё вместе",
            "Продал 12 яиц, за всю дюжину 180 рублей",
            "Продала 12 штук яиц, 180 ₽ за всю дюжину",
            "Продал 12 яиц, за целую партию 180 рублей",
            "Продала 12 штук яиц, 180 ₽ за целую партию",
            "Продал 12 яиц, за эти яйца 180 рублей",
            "Продала 12 штук яиц, 180 ₽ за эти яйца"
        )) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, "Яйца", result.title)
            assertEquals(text, 12.0, result.count)
            assertEquals(text, 180.0, result.priceTotal)
            assertNull(text, result.pricePerUnit)
        }
        val weight = sale("Продали 5 кг яблок, за весь вес 400 руб.")
        assertNull(weight.missingSlot())
        assertEquals(400.0, weight.priceTotal!!, 0.0)
    }

    @Test fun aPeriodOrServiceDoesNotPriceTheBatch() {
        for (text in listOf("Продал 12 яиц, за все выходные 180 рублей",
            "Продал 12 яиц, за десяток 180 рублей",
            "Продал 12 яиц, за всю доставку 180 рублей", "Продал 12 яиц, за всё время 180 рублей",
            "Продал 12 яиц, за эту неделю 180 рублей", "Продал 12 яиц, за каждую коробку 180 рублей")) {
            val result = AssistantNlu().parse(text, context)
            assertFalse(text, result is ParsedCommand.Write && result.missingSlot() == null)
        }
    }

    @Test fun perPieceKeepsTheDateAndDoesNotConsumeTheQuantity() {
        for ((text, date) in listOf(
            "Яйца проданы вчера, 10 штук, каждое яйцо за 12 рублей" to context.today.minusDays(1),
            "Продано 10 яиц. Заплатили по 12 руб. за каждое яйцо" to context.today,
            "Яиц продано 10, за каждое — по 12 рублей" to context.today
        )) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, date, result.date)
            assertEquals(text, 10.0, result.count)
            assertEquals(text, 12.0, result.pricePerUnit)
            assertNull(text, result.priceTotal)
        }
    }

    @Test fun collectiveNameDescribesTheEntireMeasuredBatch() {
        for (text in listOf("Продано груш 4 кг, за весь сбор 320 рублей",
            "Продала 4 кг груш, 320 рублей за весь урожай",
            "Проведи продажу 4 кг груш, за все плоды 320 ₽",
            "Отметь продажу груш, 4 кг. Стоимость всей покупки 320 руб.",
            "Продажа груш 4 кг, стоимость всей поставки 320 ₽")) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, "Груши", result.title)
            assertEquals(text, 320.0, result.priceTotal)
            assertNull(text, result.pricePerUnit)
        }
    }

    @Test fun repeatedSaleOrPeriodIsNotASingleDatedPayment() {
        for (text in listOf("Продажа яблок, за всю зиму 8 кг, стоимость 960 рублей",
            "Продажа яиц: за всё лето 50 штук, стоимость 650 ₽",
            "За весь прошлый год продано 30 кг груш, цена 3000 руб",
            "Продал 10 яиц за 12 руб. каждый день")) {
            val result = AssistantNlu().parse(text, context)
            assertFalse(text, result is ParsedCommand.Write && result.missingSlot() == null)
        }
    }

    @Test fun oneInTheRateDoesNotCountAsAnotherQuantity() {
        val text = "Вчера продали овёс, 20 кг. Цена одного килограмма 23 рубля, итого за весь мешок 460 рублей"
        val catalog = context.copy(productTitles = listOf(KnownProduct("Овёс", Suffix.KILOGRAM)))
        val result = AssistantNlu().parse(text, catalog) as ParsedCommand.AddSale
        assertNull(result.missingSlot())
        assertTrue(tokenizeRu(text).verifiedSalePair(result))
        assertEquals(20.0, result.count!!, 0.0)
        assertEquals(23.0, result.pricePerUnit!!, 0.0)
    }

    @Test fun dativeRubleIsACurrencyAndParticipatesInTheTotalCheck() {
        val text = "Вчера продала зерно по 21 рублю за килограмм, за весь мешок получила 1050 рублей, вес 50 кг"
        assertEquals(Suffix.RUBLE, Units.currency("рублю"))
        val catalog = context.copy(productTitles = listOf(KnownProduct("Зерно", Suffix.KILOGRAM)))
        val result = AssistantNlu().parse(text, catalog) as ParsedCommand.AddSale
        assertNull(result.missingSlot())
        assertTrue(tokenizeRu(text).verifiedSalePair(result))
        assertEquals(21.0, result.pricePerUnit!!, 0.0)
    }

    @Test fun compareTheTotalAfterConvertingTheWeight() {
        val text = "Продали 750 г сыра по 800 рублей за килограмм, за весь кусок взяли 600 рублей"
        val catalog = context.copy(productTitles = listOf(KnownProduct("Сыр", Suffix.KILOGRAM)))
        val result = AssistantNlu().parse(text, catalog) as ParsedCommand.AddSale
        assertNull(result.missingSlot())
        assertTrue(tokenizeRu(text).verifiedSalePair(result))
        assertEquals(0.75, result.count!!, 0.0)
        assertEquals(800.0, result.pricePerUnit!!, 0.0)
    }

    @Test fun plantsAndMilkSourceAreNotAnimalNames() {
        for (text in listOf("Вчера с молодых деревьев в саду сняли 23 кг яблок, учти сбор",
            "С утреннего удоя сняли 3,2 л сливок, запиши результат сепарации",
            "Сбор яблок с нижнего ряда закончили, внеси за вчера всю партию весом 31 кг")) {
            val result = SlotExtractor(tokenizeRu(text), context, text).production()
            assertNull(text, result.animalChoices)
            assertNull(text, result.animal)
        }
    }

    @Test fun wholeBatchMayPrecedeOrFollowTheAmount() {
        for ((text, expected) in listOf(
            "За все проданные 5 кг моркови взял 225 руб." to 225.0,
            "Продажа: 720 рублей за все 6 кг груш" to 720.0,
            "Получилось 120 руб. со всей продажи 3 кг творога" to 120.0,
            "Груши проданы, 9 кг. За весь товар отдали 540 руб." to 540.0,
            "Девять килограммов груш продал, за всю партию мне дали 540 рублей" to 540.0
        )) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, expected, result.priceTotal)
            assertNull(text, result.pricePerUnit)
        }
    }

    @Test fun productionLabelCanIncludeThePeriodAndAnAdjective() {
        val catalog = context.copy(productTitles = context.productTitles + KnownProduct("Сыр", Suffix.KILOGRAM))
        for ((text, title) in listOf(
            "Сыр собственного производства за вчера — 9 кг" to "Сыр",
            "Свежие яблоки, сбор за день — 9 кг" to "Яблоки",
            "Собрали урожай. Яблоки — 9 кг" to "Яблоки"
        )) {
            val result = AssistantNlu().parse(text, catalog) as ParsedCommand.AddProduction
            assertNull(text, result.missingSlot())
            assertEquals(text, title, result.title)
            assertEquals(text, 9.0, result.count)
        }
    }

    @Test fun harvestPlaceWithPossessiveDoesNotReferToAnAnimal() {
        val result = AssistantNlu().parse("В журнал за вчера внеси 16 кг яблок с нашего участка", context)
            as ParsedCommand.AddProduction
        assertNull(result.missingSlot())
        assertNull(result.animal)
        assertEquals("Яблоки", result.title)
        assertEquals(context.today.minusDays(1), result.date)
    }

    @Test fun eachMeansPerPieceEvenWithoutUnitWord() {
        for (text in listOf("Продал 10 яиц за 12 рублей каждое",
            "Десять яиц продали, за каждое взяли 12 рублей", "Продано 10 яиц, каждое стоило 12 рублей")) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, 12.0, result.pricePerUnit)
            assertNull(text, result.priceTotal)
        }
    }

    @Test fun paymentVerbAloneDoesNotOverrideExplicitUnit() {
        val result = sale("За каждый килограмм творога заплатили 40 рублей, продано 3 кг")
        assertNull(result.missingSlot())
        assertEquals(40.0, result.pricePerUnit!!, 0.0)
        assertNull(result.priceTotal)
    }

    @Test fun impersonalPaymentAndBatchProceeds() {
        for (text in listOf("Покупатель заплатил 120 рублей за все 3 кг творога, оформи продажу",
            "Впиши продажу. После реализации 3 кг творога получили 120 ₽",
            "Сумма за 3 кг творога составила 120 рублей, запиши продажу",
            "Продано 3 кг творога, получили за весь объём 120 руб.")) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, 120.0, result.priceTotal)
            assertNull(text, result.buyer)
        }
    }

    @Test fun batchWeightKeepsTheCatalogUnitAndInflectedName() {
        val catalog = context.copy(productTitles = listOf("Яблоки", "Морковь", "Груши").map {
            KnownProduct(it, Suffix.GRAM)
        })
        for ((text, title, grams) in listOf(
            Triple("Вес собранных груш составил 12,5 кг, добавь", "Груши", 12500.0),
            Triple("Взвесил морковь после сбора, запиши полученный вес 31 кг", "Морковь", 31000.0),
            Triple("Запиши результат сбора яблок: 14,5 кг", "Яблоки", 14500.0)
        )) {
            val result = AssistantNlu().parse(text, catalog) as ParsedCommand.AddProduction
            assertNull(text, result.missingSlot())
            assertEquals(text, title, result.title)
            assertEquals(text, Suffix.GRAM, result.suffix)
            assertEquals(text, grams, result.count)
        }
    }

    @Test fun rateAppliesOnceAndTheTotalChecksTheConvertedQuantity() {
        val result = sale("Продал 500 г творога по цене 380 ₽/кг")
        assertNull(result.missingSlot())
        assertEquals(Suffix.KILOGRAM, result.suffix)
        assertEquals(0.5, result.count!!, 0.0)
        assertEquals(380.0, result.pricePerUnit!!, 0.0)
        val checked = sale("Продал за вчера 2 л молока по 95 рублей, итого 190 рублей")
        assertNull(checked.missingSlot())
        assertEquals(95.0, checked.pricePerUnit!!, 0.0)
        assertNull(checked.priceTotal)
        assertEquals(context.today.minusDays(1), checked.date)
    }

    @Test fun priceForEachUnitCanAppearBeforeOrAfterQuantity() {
        for ((text, count, rate) in listOf(
            Triple("Продала 5 л сливок, каждый литр за 150 рублей", 5.0, 150.0),
            Triple("За литр молока взял 90 рублей, продал 2,5 л", 2.5, 90.0),
            Triple("Оформи продажу за вчера, 12 яиц. Цена за одно яйцо 14 рублей", 12.0, 14.0),
            Triple("Продали морковь, 7 кг по цене 46,50 руб. за 1 кг", 7.0, 46.5),
            Triple("Вчера продал 6 кг яблок. За килограмм получил 45 рублей", 6.0, 45.0)
        )) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertEquals(text, count, result.count)
            assertEquals(text, rate, result.pricePerUnit)
            assertNull(text, result.priceTotal)
        }
    }

    @Test fun revenueIsTheTotalForTheBatch() {
        for ((text, total) in listOf(
            "Продали 4 кг груш, сумма покупки составила 280 рублей" to 280.0,
            "Получили 510 руб. за проданные 3 л сливок" to 510.0,
            "Выручка от продажи 24 яиц составила 312 ₽, занеси" to 312.0,
            "Продано 4 кг творога. Вся партия обошлась покупателю в 1400 рублей" to 1400.0
        )) {
            val result = sale(text)
            assertNull(text, result.missingSlot())
            assertNull(text, result.pricePerUnit)
            assertNull(text, result.buyer)
            assertEquals(text, total, result.priceTotal)
        }
    }

    @Test fun costAndDateDoNotSpecifyAPriceBasis() {
        for (text in listOf("Запиши продажу за вчера, 4 л молока, стоимость 320 рублей",
            "Продал 10 яиц, стоимость 120 рублей", "За вчера внеси продажу 4 кг груш стоимостью 260 рублей")) {
            assertEquals(text, MissingSlot.PRICE_BASIS, sale(text).missingSlot())
        }
    }

    @Test fun inconsistentRatesDoNotCreateAProposal() {
        for (text in listOf("Продал 10 яиц, всего 12 рублей за каждое",
            "Вчера продал 18 кг картофеля по 40 рублей за кг, за весь мешок получил 620 рублей",
            "За весь объём молока получили 720 рублей, продано 8 л по 95 рублей за литр",
            "Продал 4 кг сыра по 200 рублей за полкило",
            "Вчера продал 5 л молока по 85 рублей, выручка 300 рублей",
            "Продала 2 кг яблок, цена за литр 50 руб",
            "Укажи продажу за сегодня: 6 кг моркови. Сумма 180 рублей за кг")) {
            val result = AssistantNlu().parse(text, context)
            assertFalse(text, result is ParsedCommand.Write && result.missingSlot() == null)
        }
    }
}

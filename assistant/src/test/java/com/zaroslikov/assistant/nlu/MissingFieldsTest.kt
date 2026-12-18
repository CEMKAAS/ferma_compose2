package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MissingFieldsTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Молоко", Suffix.LITERS),
            KnownProduct("Молоко", Suffix.LITERS, true),
            KnownProduct("Сыр", Suffix.KILOGRAM)
        ),
        today = LocalDate.of(2026, 11, 28)
    )

    @Test fun priceLabelDoesNotSelectBasis() {
        val sale = nlu.parse("Продала 1,8 л своего молока 20 октября, в графе цены стоит 144 рубля", ctx)
            as ParsedCommand.AddSale
        assertEquals(MissingSlot.PRICE_BASIS, sale.missingSlot())
        assertEquals(1.8, sale.count!!, 0.0)
        assertEquals(LocalDate.of(2026, 10, 20), sale.date)
        val total = nlu.parse("За всё", ctx, sale) as ParsedCommand.AddSale
        assertNull(total.missingSlot())
        assertEquals(144.0, total.priceTotal!!, 0.0)
        assertNull(total.pricePerUnit)
        val rate = nlu.parse("За литр", ctx, sale) as ParsedCommand.AddSale
        assertNull(rate.missingSlot())
        assertEquals(144.0, rate.pricePerUnit!!, 0.0)
        assertNull(rate.priceTotal)
    }

    @Test fun missingTitlesPreserveOtherFields() {
        val expense = nlu.parse("Внеси по чеку за 7 октября покупку в категории Ветеринария, 200 мл за 870 рублей всего", ctx)
            as ParsedCommand.AddExpense
        assertEquals(MissingSlot.TITLE, expense.missingSlot())
        assertNull(expense.title)
        assertEquals("Ветеринария", expense.category)
        assertEquals(870.0, expense.priceTotal!!, 0.0)
        assertEquals(200.0, expense.count!!, 0.0)
        assertEquals(Suffix.MILLILITRES, expense.suffix)
        val product = nlu.parse("Укажи новый продукт в производстве за 25 ноября, 15 штук, примечание: опытная партия", ctx)
            as ParsedCommand.AddProduction
        assertEquals(MissingSlot.TITLE, product.missingSlot())
        assertNull(product.title)
        assertEquals("опытная партия", product.note)
        assertEquals(15.0, product.count!!, 0.0)
        assertEquals(LocalDate.of(2026, 11, 25), product.date)
    }

    @Test fun declaredUnitIsNotOneItem() {
        for (label in listOf("единица литр", "единица измерения — л")) {
            val product = nlu.parse("На 17 октября занеси производство нового продукта «Простокваша», $label", ctx)
                as ParsedCommand.AddProduction
            assertEquals(MissingSlot.COUNT, product.missingSlot())
            assertNull(product.count)
            assertEquals(Suffix.LITERS, product.suffix)
            assertEquals("Простокваша", product.title)
        }
        val sale = nlu.parse("Продала литр своего молока по 90 рублей", ctx) as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals(1.0, sale.count!!, 0.0)
        assertEquals(90.0, sale.pricePerUnit!!, 0.0)
    }

    @Test fun numericReplyUsesDeclaredUnitBeforeConversion() {
        for (name in listOf("Настой", "Молоко")) {
            val draft = nlu.parse("Внеси продукт «$name», единица миллилитр", ctx) as ParsedCommand.AddProduction
            assertEquals(MissingSlot.COUNT, draft.missingSlot())
            assertEquals(Suffix.MILLILITRES, draft.suffix)
            val filled = nlu.parse("500", ctx, draft) as ParsedCommand.AddProduction
            assertEquals(Suffix.LITERS, filled.suffix)
            assertEquals(0.5, filled.count!!, 0.0)
            assertNull(filled.missingSlot())
        }
        val draft = nlu.parse("Внеси продукт «Настой», единица литр", ctx) as ParsedCommand.AddProduction
        val mismatch = nlu.parse("Получилось 1750 граммов", ctx, draft) as ParsedCommand.AddProduction
        assertEquals(MissingSlot.UNIT, mismatch.missingSlot())
        assertNull(mismatch.count)
        assertEquals(Suffix.LITERS, mismatch.suffix)
        assertEquals(draft.copy(count = 1.75), nlu.parse("1750 мл", ctx, mismatch))
    }

    @Test fun numbersAndDatesInQuotedNamesCannotLeakToNextTurn() {
        for (text in listOf("Купил товар «Смесь 5 кг» за 200 рублей", "Запиши расход «Доставка вчера» за 350 рублей")) {
            val turn = nlu.turn(text, ctx, Dialogue())
            assertTrue(text, turn.command is ParsedCommand.Unsupported)
            assertNull(turn.next.write)
            val next = nlu.turn("Смесь", ctx, turn.next)
            assertNull(next.next.write)
        }
    }

    @Test fun rejectedQuantityDoesNotInvalidateAnExplicitRate() {
        val request = nlu.parse("Покупка мела −650 г по 150 рублей за килограмм", ctx) as ParsedCommand.AddExpense
        assertEquals(MissingSlot.COUNT, request.missingSlot())
        assertNull(request.count)
        assertEquals(Suffix.KILOGRAM, request.suffix)
        val fixed = nlu.parse("650 г", ctx, request) as ParsedCommand.AddExpense
        assertNull(fixed.missingSlot())
        assertEquals(0.65, fixed.count!!, 0.0)
        assertEquals(150.0, fixed.pricePerUnit!!, 0.0)
    }

    @Test fun onlyCompatibleAdjacentMeasuresCombine() {
        val milk = nlu.parse("Продал молоко, два литра и восемьсот миллилитров по 90 рублей за литр", ctx)
            as ParsedCommand.AddSale
        assertEquals(MissingSlot.ORIGIN, milk.missingSlot())
        assertEquals(2.8, milk.count!!, 0.0)
        assertEquals(Suffix.LITERS, milk.suffix)
        assertEquals(90.0, milk.pricePerUnit!!, 0.0)
        val cheese = nlu.parse("Добавь 3 кг и 50 г сыра", ctx) as ParsedCommand.AddProduction
        assertEquals(3.05, cheese.count!!, 0.0)
        assertEquals(Suffix.KILOGRAM, cheese.suffix)
        for (text in listOf("Добавь 3 кг и 50 мл сыра", "Добавь 3 кг и 2 кг сыра",
            "Добавь 3 кг сыра и 50 г мёда", "Продал 2 л и 400 мл молока и купил сыр")) {
            assertFalse(text, nlu.parse(text, ctx) is ParsedCommand.Write)
        }
    }

    @Test fun preserveFractionWhenCorrectingQuantity() {
        val draft = nlu.parse("Надоил 3 литра молока", ctx) as ParsedCommand.AddProduction
        val fixed = nlu.parse("Исправь объём на пять литров без четверти", ctx, draft)
        assertEquals(draft.copy(count = 4.75), fixed)
    }

    @Test fun explicitUnitPriceAndReportDayStayIndependent() {
        val sale = nlu.parse("Продал 750 мл молока по 90 рублей за литр", ctx) as ParsedCommand.AddSale
        assertEquals(MissingSlot.ORIGIN, sale.missingSlot())
        val resolved = nlu.parse("Своё", ctx, sale) as ParsedCommand.AddSale
        assertNull(resolved.missingSlot())
        assertEquals(ProductOrigin.ADD, resolved.productOrigin)
        assertEquals(67.5, resolved.count!! * resolved.pricePerUnit!!, 0.0)
        val report = nlu.parse("Сколько продано своего молока за 24 ноября 2026 года?", ctx) as ParsedCommand.Analysis
        assertEquals(AnalysisKind.SALES, report.kind)
        assertEquals(LocalDate.of(2026, 11, 24), report.period.begin)
        assertEquals(report.period.begin, report.period.end)
    }

    @Test fun expenseTitleIsIndependentOfCategoryAndProductMention() {
        val service = nlu.parse("Запиши в категорию «Услуги» расход «Вывоз навоза» за 350 рублей, примечание: «два рейса»", ctx)
            as ParsedCommand.AddExpense
        assertEquals("Вывоз навоза", service.title)
        assertEquals("Услуги", service.category)
        assertEquals("два рейса", service.note)
        assertNull(service.count)
        assertEquals(350.0, service.priceTotal!!, 0.0)
        val equipment = nlu.parse("Расход по статье \"Аренда весов\" за 220 рублей всего", ctx) as ParsedCommand.AddExpense
        assertEquals("Аренда весов", equipment.title)
        assertNull(equipment.missingSlot())
    }

    @Test fun quotedTitlePreservesSpellingAndRecognizedUnit() {
        val product = nlu.parse("Внеси как новый продукт «Пахта», объём полтора литра", ctx)
            as ParsedCommand.AddProduction
        assertEquals("Пахта", product.title)
        assertEquals(1.5, product.count!!, 0.0)
        val known = nlu.parse("Внеси новую продукцию «Йогурт», количество 3", ctx) as ParsedCommand.AddProduction
        assertEquals(Suffix.LITERS, known.suffix)
        assertEquals("Йогурт", known.title)
        assertTrue(known.titleResolved)
        val ambiguous = nlu.parse("Запиши расход «Мойка» или «Чистка» за 100 рублей", ctx)
        assertFalse(ambiguous is ParsedCommand.Write && ambiguous.missingSlot() == null)
    }
}

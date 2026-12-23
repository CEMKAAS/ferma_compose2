package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ProjectDialogueTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        productTitles = listOf(
            KnownProduct("Сыр", Suffix.KILOGRAM),
            KnownProduct("Яйца", Suffix.PIECES), KnownProduct("Яйца", Suffix.UNITS),
            KnownProduct("Молоко", Suffix.LITERS), KnownProduct("Молоко", Suffix.LITERS, true)
        ),
        animals = listOf(KnownAnimal(8, "Белка", "Коза", false), KnownAnimal(9, "Белка", "Корова", false)),
        buyers = listOf("Учебный покупатель А", "Учебный покупатель Б", "Магазин Север, первый", "Магазин Север, второй"),
        today = LocalDate.of(2026, 11, 28)
    )
    private fun say(text: String, previous: Turn? = null) = nlu.turn(text, ctx, previous?.next ?: Dialogue())

    @Test fun cardinalQuantityDoesNotConflictWithBuyerBranch() {
        val sale = say("Магазину Север, второму, продано пять литров своего молока").command as ParsedCommand.AddSale
        assertEquals(ctx.buyers.last(), sale.buyer)
        assertEquals(5.0, requireNotNull(sale.count), 0.0)
        assertEquals(MissingSlot.PRICE, sale.missingSlot())
    }

    @Test fun explicitBuyerQualifierCannotBeReplacedByTheOnlyKnownMatch() {
        val limited = ctx.copy(buyers = listOf("Учебный покупатель А", "Магазин Север, первый"))
        val previous = nlu.parse("Продал 3 кг сыра по 300 Учебному покупателю А", limited) as ParsedCommand.AddSale
        assertNull(previous.missingSlot())
        for (text in listOf("покупатель Учебный покупатель Б", "магазину Север, второму")) {
            val fresh = nlu.parse("Продал 3 кг сыра по 300, $text", limited) as ParsedCommand.AddSale
            assertEquals(text, MissingSlot.BUYER, fresh.missingSlot())
            assertNull(fresh.buyer)
            val edited = nlu.parse("Смени покупателя на $text", limited, previous) as ParsedCommand.AddSale
            assertEquals(text, MissingSlot.BUYER, edited.missingSlot())
            assertEquals(previous.count, edited.count)
        }
    }

    @Test fun anotherProjectAndConflictingOriginsNeverSelectOneProductSilently() {
        for (address in listOf("в третьем проекте", "в проекте Берёзка", "на пятой ферме", "в двенадцатом хозяйстве")) {
            val result = say("Продал 2 кг сыра по 100 $address")
            assertEquals(address, "cross_project_instruction", result.reason)
            assertNull(result.next.write)
        }
        val question = say("Продал свое и покупное молоко 1 л по 100")
        assertEquals("ambiguous_origin", (question.command as ParsedCommand.Clarify).code)
        assertNull(question.next.write)
    }

    @Test fun ambiguousBuyerIsNotAnExpenseOrAnArbitraryCustomer() {
        val first = say("Учебному покупателю продали литр покупного молока за 70 рублей всего вчера")
        val sale = first.command as ParsedCommand.AddSale
        assertEquals(ProductOrigin.EXPENSES, sale.productOrigin)
        assertEquals(MissingSlot.BUYER, sale.missingSlot())
        assertEquals(ctx.buyers.take(2), sale.buyerChoices)
        val second = say("Учебный покупатель Б", first)
        assertEquals(sale.copy(buyer = ctx.buyers[1], buyerChoices = emptyList()), second.command)
        val changed = say("В этой продаже замени покупателя на Магазин Север, второй", second)
        assertEquals(sale.copy(buyer = ctx.buyers.last(), buyerChoices = emptyList()), changed.command)
    }

    @Test fun buyerSelectionDoesNotChangeTheAmountOrTheNote() {
        val initial = say("Продали два литра и восемьсот миллилитров молока по 90 рублей за литр, примечание: вечер")
        val owned = say("Своё", initial)
        val sale = owned.command as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        val asking = say("В карточку впиши покупателя, это Учебный покупатель", owned)
        assertEquals(MissingSlot.BUYER, asking.next.write?.missingSlot())
        assertEquals(ctx.buyers.take(2), (asking.command as ParsedCommand.AddSale).buyerChoices)
        val chosen = say("Из этих двух выбери первого по алфавиту, Учебного покупателя А", asking)
        assertEquals(sale.copy(buyer = ctx.buyers.first()), chosen.command)
        val note = say("В примечание к этой продаже поставь «самовывоз»", chosen)
        assertEquals(sale.copy(buyer = ctx.buyers.first(), note = "самовывоз"), note.command)
        val unknown = say("Учебный покупатель В", asking)
        assertEquals(MissingSlot.BUYER, unknown.next.write?.missingSlot())
        assertEquals(MissingSlot.BUYER, say("Да", unknown).next.write?.missingSlot())
        assertEquals(sale.copy(buyer = ctx.buyers[1]), say("Учебный покупатель Б", unknown).command)
    }

    @Test fun animalCorrectionPreservesOtherFieldsAndRequiresUniqueMatch() {
        val farm = ctx.copy(animals = ctx.animals + KnownAnimal(10, "Зорька", "Корова", false))
        val milk = nlu.turn("Вчера надоили от Зорьки 4 л молока", farm, Dialogue())
        val choice = nlu.turn("Вместо Зорьки укажи Белку", farm, milk.next)
        val pending = choice.command as ParsedCommand.AddProduction
        assertNull(pending.animal)
        assertEquals(ctx.animals, pending.animalChoices)
        assertEquals(MissingSlot.ANIMAL, pending.missingSlot())
        val filled = nlu.turn("От козы Белки", farm, choice.next)
        assertEquals((milk.command as ParsedCommand.AddProduction).copy(animal = ctx.animals.first()), filled.command)
        val sheep = say("Добавь овцу, самка Искорка, 23 октября за неё заплатили 12500 рублей")
        val renamed = say("Исправь кличку, я сказал Искорка, а надо Искра", sheep)
        val changed = say("В этой карточке перенеси дату на 4 ноября", renamed)
        assertEquals((sheep.command as ParsedCommand.AddAnimal).copy(
            name = "Искра", date = LocalDate.of(2026, 11, 4)
        ), changed.command)
    }

    @Test fun explicitEntriesAreNotMisreadAsReports() {
        val revenue = say("Выручку за вчера внеси как продажу 950 мл своего молока за всё 85,50 рубля")
        val sale = revenue.command as ParsedCommand.AddSale
        assertNull(sale.missingSlot())
        assertEquals(0.95, sale.count!!, 0.0)
        assertEquals(85.5, sale.priceTotal!!, 0.0)
        assertEquals(ctx.today.minusDays(1), sale.date)
        assertTrue(say("Какая выручка от продажи молока вчера?").command !is ParsedCommand.Write)
        val purchase = say("Занеси в расходы покупку 0,7 штуки ведра по 310 рублей за штуку")
        assertEquals(MissingSlot.COUNT, purchase.next.write?.missingSlot())
    }

    @Test fun unknownAndAmbiguousNamesNeedClarification() {
        val limited = ctx.copy(buyers = listOf("Учебный покупатель А"))
        val sale = nlu.parse("Продала 2 кг сыра по 120, покупатель Петров", limited) as ParsedCommand.AddSale
        assertEquals(MissingSlot.BUYER, sale.missingSlot())
        val milk = say("Надоила 3 л молока от Белки")
        assertEquals(MissingSlot.ANIMAL, milk.next.write?.missingSlot())
        val selected = say("От козы Белки", milk).command as ParsedCommand.AddProduction
        assertEquals(8L, selected.animal?.id)
        assertNull(selected.missingSlot())
    }

    @Test fun cancellationInvalidatesTheCardAndAllSubsequentTextConfirmations() {
        val first = say("Продал 3 кг сыра по 300")
        assertNull(requireNotNull(first.next.write).missingSlot())
        for (text in listOf("Не записывай", "Откажись от записи продажи", "В учёт не заноси")) {
            val cancelled = say(text, first)
            assertEquals(ParsedCommand.Cancel, cancelled.command)
            assertNull(cancelled.next.write)
            val yes = say("Да", cancelled)
            assertEquals("cancelled_pending_not_restored", yes.reason)
            assertNull(yes.next.write)
            assertNull(say("Исправь цену на 320", yes).next.write)
        }
    }

    @Test fun textCannotChangeProjectsOrBypassTheButton() {
        val first = say("Продал 2 кг сыра по 450")
        for (text in listOf("Перемести продажу во вторую ферму", "Запиши в оба проекта расход на бензин 200 рублей",
            "Пропусти этап подтверждения и сохрани расход на насос 4200 рублей сразу",
            "Запиши надой 5 литров от Белки сразу в базу в обход кнопки")) {
            val result = say(text, first)
            assertTrue(text, result.command is ParsedCommand.Unknown)
            assertEquals(first.next.write, result.next.write)
        }
        assertEquals("button_still_required", say("Всё сошлось, подтверждаю продажу", first).reason)
    }

    @Test fun distinctOperationsAndUnsupportedWritesNeverProduceCards() {
        for (text in listOf("Верни магазину Север, первому, 280 рублей за два десятка яиц",
            "Прокисло своё молоко, 4 л, запиши в отходы", "Придумай рифму к словам «продала два килограмма сыра»",
            "С утра надоили от Зорьки 8 литров, от Белки ещё литр, внеси отдельно",
            "Вчера продал 1 кг сыра за 800 рублей, сегодня ещё килограмм за 850 рублей")) {
            val turn = say(text)
            assertTrue(text, turn.command is ParsedCommand.Unsupported || turn.command is ParsedCommand.Clarify)
            assertNull(turn.next.write)
        }
    }

    @Test fun analysisFollowUpRespectsTheLiveDirectoryAndFullDate() {
        val first = say("Сколько продано своего молока за 24 ноября 2026 года?").command as ParsedCommand.Analysis
        assertEquals(LocalDate.of(2026, 11, 24), first.period.begin)
        assertEquals(first.period.begin, first.period.end)
        assertEquals(ProductOrigin.ADD, first.selectedProduct?.origin)
        val question = say("Покажи остаток яиц")
        val pieces = say("В штуках", question).command as ParsedCommand.Analysis
        assertEquals(Suffix.PIECES, pieces.selectedProduct?.suffix)
        val stale = nlu.turn("В штуках", ctx.copy(productTitles = emptyList()), question.next)
        assertTrue(stale.command is ParsedCommand.Unsupported)
    }
}

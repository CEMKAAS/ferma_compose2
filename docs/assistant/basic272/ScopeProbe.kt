package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Проверяем границы обоих режимов через общий маршрутизатор. Доступ к данным не нужен. */
class ScopeProbe {
    private val today = LocalDate.of(2027, 1, 1)
    private val milk = KnownProduct("Молоко", Suffix.LITERS)
    private val egg = KnownProduct("Яйца", Suffix.PIECES)
    private val context = NluContext(today = today, productTitles = listOf(
        egg, milk, milk.copy(origin = ProductOrigin.EXPENSES, isExpense = true),
        KnownProduct("Зерно", Suffix.KILOGRAM), KnownProduct("Сыр", Suffix.KILOGRAM)
    ))

    @Test fun allRoutesBeforeAndAfter() = runBlocking {
        val examples = mapOf(
            "Последняя продукция" to "farm.production.list",
            "Последние продажи: яйца" to "farm.sales.list",
            "Последние расходы" to "farm.expenses.list",
            "Последние списания" to "farm.writeoff.list",
            "Движения: Молоко" to "farm.movements.list",
            "Покажи заметки" to "farm.notes.list",
            "Покажи заметку №3" to "farm.note.get",
            "Добавь заметку Посев: проверить всходы" to "farm.note.add",
            "Измени заметку №9: Проверить" to "farm.note.edit",
            "Удали заметку №9" to "farm.note.delete",
            "Найди клиента: Иван" to "crm.clients.list",
            "Клиент №5" to "crm.client.get",
            "Заметка клиенту Иванов: Продал 10 яиц" to "crm.note.add",
            "Покажи списки задач" to "todo.lists.list",
            "Задачи на завтра: сено" to "todo.tasks.list",
            "Добавь задачу в список №4 на завтра: Продал молоко" to "todo.task.add",
            "Перенеси задачу №3 на завтра" to "todo.task.due",
            "Заверши задачу №2" to "todo.task.done",
            "Календарь на завтра" to "calendar.events.list",
            "Добавь событие завтра в 9:30: Удали задачу" to "calendar.event.add",
            "Перенеси событие №7 на послезавтра" to "calendar.event.move",
            "Удали событие №7" to "calendar.event.delete",
            "Сколько яиц продал в сентябре" to "farm.analysis",
            "Сколько молока на складе?" to "farm.analysis.clarify",
            "Добавь корову Зорьку" to "farm.animal.add",
            "Купил 20 кг зерна за 800 рублей" to "farm.expense.add",
            "Собрал 30 яиц" to "farm.production.add",
            "Продал 10 яиц по 12 рублей" to "farm.sale.add"
        )
        assertEquals(28, examples.values.toSet().size)
        for ((text, expected) in examples) {
            for (trial in listOf(false, true)) {
                val chat = FarmDialogue()
                val route = chat.submit(text, { context }, basicTrial = trial,
                    renderRecord = { record, _ -> record.name }) { turn, _ ->
                    when (val c = turn.command) {
                        is ParsedCommand.Write -> c.toCommand().name
                        is ParsedCommand.Analysis -> c.toCommand().name
                        is ParsedCommand.Clarify -> c.toClarification().subject?.name ?: "ask"
                        else -> "blocked"
                    }
                }
                val allowed = !trial || expected in setOf("farm.expense.add", "farm.production.add", "farm.sale.add")
                println("trial=$trial  $expected  $route  preview=${chat.session.preview != null}")
                assertEquals(text, if (allowed) expected else "blocked", route)
                if (!allowed) {
                    assertNull(text, chat.session.state.draft)
                    assertNull(text, chat.session.preview)
                }
            }
        }
    }

    @Test fun clarificationNamesTheMissingField() = runBlocking {
        for (trial in listOf(false, true)) {
            for ((text, expected) in mapOf(
                "Продал 2 л молока за 180 рублей" to MissingSlot.ORIGIN,
                "Продано 3 литра по 100 рублей за литр" to MissingSlot.TITLE,
                "Собрал яйца" to MissingSlot.COUNT,
                "Внеси в продукцию 6 л творога" to MissingSlot.UNIT,
                "Внеси продажу 4 молока по 90 рублей" to MissingSlot.UNIT,
                "Продал 10 яиц, стоимость 120 рублей" to MissingSlot.PRICE_BASIS
            )) {
                val chat = FarmDialogue()
                // За один раз оставляем неизвестным ровно одно поле.
                val catalog = context.productTitles.filter { !it.isExpense || expected == MissingSlot.ORIGIN } +
                    KnownProduct("Творог", Suffix.KILOGRAM)
                val result = chat.submit(text, { context.copy(productTitles = catalog) },
                    basicTrial = trial) { turn, _ -> turn.command }
                val field = when (result) {
                    is ParsedCommand.Write -> result.missingSlot()?.name
                    is ParsedCommand.Clarify -> result.field.uppercase()
                    else -> null
                }
                println("trial=$trial  $text  $field  $result")
                assertNull(text, chat.session.preview)
                assertEquals(text, expected.name, field)
            }
        }
    }

    @Test fun originAndQuestionAreIndependentOfCatalogOrder() = runBlocking {
        for (trial in listOf(false, true)) {
            for (products in listOf(context.productTitles, context.productTitles.reversed())) {
                for ((text, origin) in mapOf(
                    "Продал 1,5 литра своего молока по 80 рублей" to ProductOrigin.ADD,
                    "Продал 2 л покупного молока за 170 рублей всего" to ProductOrigin.EXPENSES,
                    "Продал 2 л молока за 180 рублей" to null
                )) {
                    val chat = FarmDialogue()
                    val parsed = chat.submit(text, { context.copy(productTitles = products) }, basicTrial = trial) {
                        turn, _ -> turn.command
                    } as ParsedCommand.AddSale
                    assertEquals(text, origin, parsed.productOrigin)
                    assertEquals(text, origin != null, chat.session.preview != null)
                    if (origin == null) assertEquals(text, MissingSlot.ORIGIN, parsed.missingSlot())
                }
            }
        }
    }
}

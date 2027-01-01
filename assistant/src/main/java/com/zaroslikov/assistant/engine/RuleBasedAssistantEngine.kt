package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.core.Conversation
import com.zaroslikov.assistant.core.Recognizer
import com.zaroslikov.assistant.nlu.Dialogue
import com.zaroslikov.assistant.nlu.Turn
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.RuDates
import com.zaroslikov.assistant.nlu.SlotExtractor
import com.zaroslikov.assistant.nlu.Units
import com.zaroslikov.assistant.tools.FarmValidator
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmScope
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

/** Штатная конфигурация использует только NLU. Альтернативный маршрут проверяется в тестах. */
@Singleton
class RuleBasedAssistantEngine internal constructor(
    private val analytics: AnalyticsService,
    private val alternative: Recognizer?
) : AssistantEngine {

    @Inject constructor(analytics: AnalyticsService) : this(analytics, null)

    override fun newDialogue(projectId: Long, nowMillis: () -> Long) =
        FarmDialogue(Conversation(projectId, nowMillis), alternative)

    override fun greeting(ctx: ProjectContext): AssistantReply = AssistantReply(
        text = "Здравствуйте! Я помощник хозяйства" + (if (ctx.projectTitle.isNotBlank()) " «${ctx.projectTitle}»" else "") +
                ". Работаю без интернета: скажите или напишите, что записать, или спросите о продукции.",
        suggestions = EXAMPLES
    )

    override suspend fun present(turn: Turn, ctx: ProjectContext, state: Dialogue): AssistantReply {
        val reply = when (val command = turn.command) {
            ParsedCommand.Confirm -> when {
                state.write == null -> AssistantReply("Пока нечего подтверждать. Скажите, что записать.", suggestions = EXAMPLES.take(3))
                state.write.missingSlot() != null -> writeReply(state.write, ctx)
                else -> AssistantReply("Проверьте карточку и нажмите «Записать».",
                    action = describe(state.write, ctx), repeatsCard = true)
            }
            ParsedCommand.Cancel -> AssistantReply(if (state.write == null) "Хорошо." else "Отменил. Ничего не записано.")
            ParsedCommand.Help -> AssistantReply(HELP_TEXT, suggestions = EXAMPLES)
            is ParsedCommand.Clarify -> AssistantReply(command.question)
            is ParsedCommand.Unsupported -> AssistantReply(command.reason)
            is ParsedCommand.Unknown -> AssistantReply(
                "Не понял команду. Уточните, что записать или показать.", suggestions = EXAMPLES.take(3)
            )
            is ParsedCommand.Analysis -> analytics.answer(command, ctx).let { AssistantReply(it.text, analysis = it.card) }
            is ParsedCommand.Write -> writeReply(command, ctx)
        }
        return reply
    }

    private fun writeReply(command: ParsedCommand.Write, ctx: ProjectContext): AssistantReply {
        val missing = command.missingSlot()
        if (missing != null) {
            return AssistantReply(question(command, missing, ctx))
        }
        val card = describe(command, ctx)
        return AssistantReply(text = intro(command), action = card)
    }

    private fun question(command: ParsedCommand.Write, missing: MissingSlot, ctx: ProjectContext): String {
        val what = (command as? ParsedCommand.AddProduction)?.title
            ?: (command as? ParsedCommand.AddSale)?.title
            ?: (command as? ParsedCommand.AddExpense)?.title
        when (command.issue?.code) {
            SlotExtractor.GROUP_PRICE -> return "Укажите цену за одну штуку или сумму за всю партию."
            "fractional_piece_count" -> return "Сколько штук записать? Укажите целое положительное число."
            "conflicting_unit_and_total_price" -> return "Цена и итог расходятся. Назовите одну сумму за всё."
            "incompatible_unit" -> return "Единица не подходит к товару. Уточните количество и единицу."
            "quantity_unit_changed" -> return "Единица отличается от указанной ранее. Уточните количество в исходных единицах."
        }
        return when (missing) {
            MissingSlot.DATE -> "Уточните дату в формате ДД.ММ.ГГГГ."
            MissingSlot.CURRENCY -> "Уточните сумму в валюте проекта (" + Units.label(ctx.currency) + ")."
            MissingSlot.TITLE -> when (command) {
                is ParsedCommand.AddSale -> "Что продали? Назовите продукт."
                is ParsedCommand.AddExpense -> "На что потратили? Назовите покупку."
                else -> "Что записать? Назовите продукт."
            }

            MissingSlot.COUNT -> if (what.isNullOrBlank()) "Укажите количество и единицу измерения."
                else "Укажите количество и единицу измерения для товара «$what»."
            MissingSlot.PRICE -> when (command) {
                is ParsedCommand.AddSale -> "По какой цене" + (if (what != null) " продали ${genitiveHint(what)}" else "") + "? Скажите «по 80» за единицу или «за 800» всего."
                else -> "Сколько заплатили" + (if (what != null) " за ${genitiveHint(what)}" else "") + "?"
            }

            MissingSlot.ANIMAL_TYPE -> "Какое животное добавить? Например, «корову Зорьку» или «20 кур»."
            MissingSlot.ANIMAL_NAME -> "Как назовём животное?"
            MissingSlot.HEAD_COUNT -> "Сколько голов? Назовите целое положительное число."
            MissingSlot.ORIGIN -> "Какой товар продали — свой или покупной?"
            MissingSlot.BUYER -> {
                val buyers = (command as ParsedCommand.AddSale).buyerChoices
                if (buyers.isEmpty()) "Уточните покупателя. Назовите полное имя из справочника."
                else "Кому продали? " + buyers.joinToString(" или ")
            }
            MissingSlot.UNIT -> {
                val choices = when (command) {
                    is ParsedCommand.AddSale -> command.productChoices
                    is ParsedCommand.AddProduction -> command.productChoices
                    else -> emptyList()
                }.map { Units.label(it.suffix) }.distinct()
                if (choices.isEmpty()) "В каких единицах указано количество?"
                else "Уточните единицу товара (" + choices.joinToString(" или ") + ")."
            }
            MissingSlot.PRICE_BASIS -> "Это цена за единицу или за всё?"
            MissingSlot.ANIMAL -> {
                val choices = (command as ParsedCommand.AddProduction).animalChoices.orEmpty()
                if (choices.isEmpty()) "От какого животного? Назовите кличку из хозяйства."
                else "Уточните животное: " + choices.joinToString(" или ") { "${it.type} ${it.name}" }
            }
        }
    }

    /** Название в кавычках — не склоняем, чтобы не портить слово пользователя. */
    private fun genitiveHint(title: String): String = "«$title»"

    private fun intro(command: ParsedCommand.Write): String = when (command) {
        is ParsedCommand.AddProduction -> "Записать продукцию?"
        is ParsedCommand.AddSale -> "Записать продажу?"
        is ParsedCommand.AddExpense -> "Записать расход?"
        is ParsedCommand.AddAnimal -> if (command.isGroup) "Добавить группу животных?" else "Добавить животное?"
    }

    override fun describe(command: ParsedCommand.Write, ctx: ProjectContext): ActionCard {
        val today = ctx.nlu.today
        val scope = FarmScope(ctx.idPT, ctx.currency)
        val change = FarmValidator.decode(command.toCommand(), scope, today)
        fun money(amount: BigDecimal) = amount.label(scope.currency)
        fun MutableList<CardRow>.note(text: String) {
            if (text.isNotEmpty()) add(CardRow("Примечание", text))
        }

        return when (change) {
            is FarmChange.Production -> ActionCard(command, "Продукция: ${change.title}", buildList {
                add(CardRow("Количество", change.count.label(change.suffix)))
                change.animal?.let {
                    val label = if (it.isGroup) "Группа" else "Животное"
                    add(CardRow(label, "${it.name} (${it.type}, №${it.id})"))
                }
                add(CardRow("Дата", RuDates.dayLabel(change.date, today)))
                note(change.note)
                if (command is ParsedCommand.AddProduction && !command.titleResolved) {
                    add(CardRow("Название", "новое — проверьте написание"))
                }
            })
            is FarmChange.Sale -> ActionCard(command, "Продажа: ${change.title}", buildList {
                val quantity = change.count.label(change.suffix)
                add(CardRow("Количество", quantity))
                val price = money(change.price)
                val rounded = (change.price * change.count).compareTo(change.total) != 0
                add(CardRow("Цена за ${Units.label(change.suffix)}", if (rounded) "≈ $price" else price))
                add(CardRow("Сумма", money(change.total)))
                add(CardRow("Товар", when (change.origin) {
                    ProductOrigin.ADD -> "Свой"
                    ProductOrigin.EXPENSES -> "Покупной"
                    ProductOrigin.SALE -> "Из продаж"
                }))
                add(CardRow("Склад", if (change.origin == ProductOrigin.SALE) "Без списания" else "−$quantity"))
                change.buyer?.let { add(CardRow("Покупатель", it)) }
                add(CardRow("Дата", RuDates.dayLabel(change.date, today)))
                note(change.note)
            })
            is FarmChange.Expense -> ActionCard(command, "Расход: ${change.title}", buildList {
                add(CardRow("Количество", change.count.label(change.suffix)))
                if (change.perUnit) add(CardRow("Цена за ${Units.label(change.suffix)}", money(change.price)))
                add(CardRow("Сумма", money(change.total)))
                change.category?.let { add(CardRow("Категория", it)) }
                add(CardRow("Дата", RuDates.dayLabel(change.date, today)))
                note(change.note)
            })
            is FarmChange.Animal -> {
                val group = change.count > 1
                val title = if (group) "Группа: ${change.name}" else "Животное: ${change.name}"
                ActionCard(command, title, buildList {
                    add(CardRow("Вид", change.type))
                    if (group) add(CardRow("Поголовье", "${change.count} гол"))
                    if (!group || change.sex != null) {
                        add(CardRow("Пол", when {
                            group -> if (change.sex == true) "самцы" else "самки"
                            else -> if (change.sex == true) "самец" else "самка"
                        }))
                    }
                    val dateLabel = when {
                        change.total != null -> "Дата поступления"
                        group -> "Дата"
                        else -> "Дата рождения"
                    }
                    add(CardRow(dateLabel, RuDates.dayLabel(change.date, today)))
                    if (change.perUnit) add(CardRow("За голову", money(requireNotNull(change.price))))
                    change.total?.let {
                        add(CardRow("Расход", money(it)))
                        add(CardRow("Категория", "Покупка животных"))
                    }
                    note(change.note)
                })
            }
            is FarmChange.NoteAdd, is FarmChange.NoteEdit, is FarmChange.NoteDelete, is FarmChange.Undo ->
                error("Ожидалась команда учёта хозяйства")
        }
    }

    private fun BigDecimal.label(unit: Suffix): String {
        val parts = stripTrailingZeros().toPlainString().split('.')
        val integer = parts.first().reversed().chunked(3).joinToString(" ").reversed()
        val fraction = parts.getOrNull(1)?.let { ",$it" }.orEmpty()
        return "$integer$fraction ${Units.label(unit)}"
    }

    companion object {
        val EXAMPLES = listOf(
            "Добавь 10 литров молока",
            "Продал 30 яиц по 10 рублей",
            "Купил комбикорм 40 кг за 1200",
            "Добавь корову Зорьку",
            "Сколько молока за месяц?",
            "Выручка за прошлый месяц",
            "Покажи заметки",
            "Покажи клиентов",
            "Покажи задачи",
            "Календарь на завтра",
            "Последние продажи"
        )

        val HELP_TEXT = """
            Я записываю данные в хозяйство и отвечаю на вопросы — всё без интернета.

            • Продукция: «добавь 10 литров молока», «собрал два десятка яиц вчера», «надоила 12 л от Зорьки».
            • Продажи: «продал 10 л молока по 80 рублей Иванову», «продала 30 яиц за 300».
            • Покупки и расходы: «купил комбикорм 40 кг за 1200», «потратил 500 на ветеринара».
            • Животные: «добавь корову Зорьку», «купил 20 кур за 5000».
            • Вопросы: «сколько молока за неделю», «сколько яиц продал в сентябре», «выручка за месяц», «остаток на складе», «сколько коров», «анализ по молоку за год».

            • Журнал хозяйства — «последние продажи», «последние расходы», «последняя продукция», «последние списания», «движения: Молоко».
            • Заметки — «покажи заметки», «найди заметки: корм», «добавь заметку Посев: проверить всходы», «измени заметку №3: полить грядки», «удали заметку №3».
            • CRM — «покажи клиентов», «найди клиента: Иван», «клиент Иванов», «заметка клиенту Иванов: перезвонить». Вместо имени можно указать номер из списка, например «клиент №5».

            • Задачи — «покажи списки задач», «задачи на сегодня», «найди задачи: корм», «добавь задачу в список №2 на завтра: Проверить поилки», «перенеси задачу №3 на 20.12.2026», «заверши задачу №3», «верни в планы задачу №3».
            • Календарь — «события на завтра», «добавь событие завтра в 09:00: Ветеринар», «перенеси событие №5 на послезавтра», «удали событие №5». Менять можно только отдельные личные события. Без нового времени при переносе сохраняется прежнее.

            Перед изменением я показываю карточку. Проверьте её и нажмите «Записать» или «Удалить». Ответ «да» повторит карточку.
        """.trimIndent()
    }
}

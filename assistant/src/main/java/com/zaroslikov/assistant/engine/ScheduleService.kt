package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.nlu.RuDates
import com.zaroslikov.assistant.tools.ScheduleArgs
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarEvent
import com.zaroslikov.calendar.domain.CalendarExternalSource
import com.zaroslikov.calendar.domain.CalendarOperationRepository
import com.zaroslikov.calendar.domain.CalendarRepeat
import com.zaroslikov.calendar.domain.CalendarRepository
import com.zaroslikov.calendar.domain.CalendarTaskSource
import com.zaroslikov.calendar.domain.eventsInMonth
import com.zaroslikov.todo.domain.model.TodoRepeatPeriod
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoListRepository
import com.zaroslikov.todo.domain.repository.TodoOperationRepository
import com.zaroslikov.todo.domain.repository.TodoTaskRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import javax.inject.Inject

/** Внешние события видны в выдаче, но никогда не являются целью команды календаря. */
class ScheduleService @Inject constructor(
    private val lists: TodoListRepository,
    private val tasks: TodoTaskRepository,
    private val calendar: CalendarRepository,
    private val external: CalendarExternalSource,
    internal val todoOps: TodoOperationRepository,
    internal val calendarOps: CalendarOperationRepository
) {
    private suspend fun projectLists(id: Long) = lists.getLists(id).first().map { it.list }
        .filter { it.idPT == id && it.id > 0 }

    internal suspend fun read(id: Long, args: ScheduleArgs.Read): AssistantReply = when (args) {
        ScheduleArgs.Lists -> listing("Списки задач", projectLists(id)) { "№${it.id} · ${it.title.label()}" }
        is ScheduleArgs.Tasks -> {
            val rows = tasks.getProjectTasks(id).first().filter {
                (args.date == null || it.item.task.dueDate == args.date.toString()) &&
                    it.item.task.title.contains(args.query, ignoreCase = true)
            }
            listing("Задачи" + (args.date?.let { " на ${RuDates.display(it)}" } ?: ""), rows) { row ->
                val task = row.item.task
                val due = listOfNotNull(task.dueDate, task.dueTime).joinToString(" ").ifEmpty { "без срока" }
                val status = row.item.status?.title?.label() ?: "статус неизвестен"
                val repeat = if (task.repeatPeriod == TodoRepeatPeriod.NONE) "" else " · повтор"
                "№${task.id} · ${task.title.label()} · ${row.listTitle.label()} · $status · $due$repeat"
            }
        }
        is ScheduleArgs.Events -> {
            val month = YearMonth.from(args.date)
            val enabled = calendar.observeCategories(id).first()
            val own = calendar.observeEvents(id, month).first()
            val other = external.observe(id).first().eventsInMonth(month)
            val rows = (own + other).filter { it.date == args.date && it.category in enabled }
                .sortedWith(compareBy({ it.time }, { it.title }))
            listing("Календарь на ${RuDates.display(args.date)} с учётом фильтров", rows) { it.describe() }
        }
    }

    private fun CalendarEvent.describe(): String {
        val series = occurrence
        val source = when {
            series != null && series.series.repeat == CalendarRepeat.NONE -> "Событие №${series.seriesId}"
            series != null -> "Серия"
            task?.source == CalendarTaskSource.TODO -> "Задача №${task?.id}"
            task?.source == CalendarTaskSource.CRM -> "Задача CRM"
            else -> "Хозяйство"
        }
        val state = if (task?.completed == true) " · выполнено" else ""
        return "${time ?: "Весь день"} · $source · ${title.label()}$state"
    }

    private fun <T> listing(title: String, rows: List<T>, describe: (T) -> String) = AssistantReply(
        buildString {
            append(title)
            if (rows.isEmpty()) append(". Ничего не найдено.")
            else {
                append(" — ${rows.size}")
                if (rows.size > 10) append(" (первые 10)")
                rows.take(10).forEach { append('\n').append(describe(it)) }
            }
        }
    )

    private fun String.label() = replace(Regex("""[\p{Cc}\p{Cf}]"""), " ").take(100)

    internal suspend fun taskChange(id: Long, args: ScheduleArgs.TaskWrite): TodoChange {
        if (args is ScheduleArgs.TaskAdd) {
            val available = projectLists(id)
            if (available.isEmpty()) throw RecordProblem("Сначала создайте список в разделе «Задачи».")
            val list = available.singleOrNull { args.listId == null || it.id == args.listId }
                ?: throw RecordProblem("Укажите номер из «Покажи списки задач». Например, «добавь задачу в список №2: Проверить корм».")
            return TodoChange.Add(list.id, list.title, args.title, args.due)
        }
        val number = when (args) {
            is ScheduleArgs.TaskDue -> args.taskId
            is ScheduleArgs.TaskDone -> args.taskId
        }
        val entry = tasks.getProjectTasks(id).first().singleOrNull { it.id == number }?.item
            ?: throw RecordProblem("Задача не найдена. Укажите номер из «Покажи задачи».")
        val task = entry.task
        if (task.repeatPeriod != TodoRepeatPeriod.NONE || task.recurrenceGenerated || entry.linkCount > 0)
            throw RecordProblem("Повторы и связанные задачи изменяйте в разделе «Задачи».")
        return when (args) {
            is ScheduleArgs.TaskDue -> {
                if (task.dueDate == args.due.toString()) throw RecordProblem("У задачи уже стоит эта дата.")
                TodoChange.Due(number, task.title, args.due)
            }
            is ScheduleArgs.TaskDone -> {
                if (entry.status?.isDone == args.done) throw RecordProblem("Задача уже в этом состоянии.")
                TodoChange.Done(number, task.title, args.done)
            }
        }
    }

    internal suspend fun eventChange(id: Long, args: ScheduleArgs.EventWrite): CalendarChange {
        suspend fun single(number: Long) = calendarOps.single(id, number)
            ?: throw RecordProblem("Укажите номер одиночного личного события. Серии и внешние записи здесь менять нельзя.")
        return when (args) {
            is ScheduleArgs.EventAdd -> CalendarChange.Add(args.title, args.date, args.time)
            is ScheduleArgs.EventMove -> {
                val before = single(args.eventId)
                val time = args.time ?: before.time
                if (args.date == before.date && time == before.time) throw RecordProblem("Дата и время уже такие.")
                CalendarChange.Move(args.eventId, before.title, args.date, time, before)
            }
            is ScheduleArgs.EventDelete -> {
                val before = single(args.eventId)
                CalendarChange.Delete(args.eventId, before.title, before)
            }
        }
    }
}

internal fun TodoChange.card(command: Command): ActionCard {
    fun show(label: String, vararg fields: CardRow) = ActionCard(null, label, fields.toList(), record = command)
    return when (this) {
        is TodoChange.Add -> show("Новая задача", CardRow("Список", "$listTitle №$listId"),
            CardRow("Задача", title), CardRow("Срок", due?.let(RuDates::display) ?: "Без срока"))
        is TodoChange.Due -> show("Перенести задачу №$taskId", CardRow("Задача", title),
            CardRow("Новая дата", RuDates.display(due)), CardRow("Время", "Без изменений"))
        is TodoChange.Done -> show("Изменить задачу №$taskId", CardRow("Задача", title),
            CardRow("Статус", if (done) "Завершённые" else "В планах"))
        is TodoChange.Undo -> error("Отмена выполняется отдельной кнопкой")
    }
}

internal fun CalendarChange.card(command: Command): ActionCard {
    fun whenLabel(date: LocalDate, time: LocalTime?) = "${RuDates.display(date)} · ${time ?: "весь день"}"
    fun show(label: String, vararg fields: CardRow) = ActionCard(null, label, fields.toList(), record = command)
    return when (this) {
        is CalendarChange.Add -> show("Личное событие", CardRow("Событие", title),
            CardRow("Когда", whenLabel(date, time)))
        is CalendarChange.Move -> show("Перенести событие №$eventId", CardRow("Событие", title),
            CardRow("Было", whenLabel(before.date, before.time)), CardRow("Станет", whenLabel(date, time)))
        is CalendarChange.Delete -> show("Удалить событие №$eventId", CardRow("Событие", title),
            CardRow("Когда", whenLabel(before.date, before.time)), CardRow("Заметка", before.note.ifBlank { "Нет" }))
        is CalendarChange.Undo -> error("Отмена выполняется отдельной кнопкой")
    }
}

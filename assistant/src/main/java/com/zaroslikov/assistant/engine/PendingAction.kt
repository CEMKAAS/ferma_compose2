package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarOperation
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoOperation
import com.zaroslikov.assistant.nlu.RuDates
import com.zaroslikov.crm.domain.repository.CrmChange
import com.zaroslikov.crm.domain.repository.CrmOperation
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmOperation

/** Ровно одна целевая база у каждой кнопки, включая отмену. */
internal sealed interface PendingAction {
    val sessionId: String
    val journal: Journal
    val undo: Boolean
    fun startingAt(time: Long): PendingAction

    data class Farm(val value: FarmOperation) : PendingAction {
        override val journal get() = Journal.FARM
        override val sessionId get() = value.sessionId
        override val undo get() = value.change is FarmChange.Undo
        override fun startingAt(time: Long) = Farm(value.copy(startedAtMs = time))
    }

    data class Crm(val value: CrmOperation) : PendingAction {
        override val journal get() = Journal.CRM
        override val sessionId get() = value.sessionId
        override val undo get() = value.change is CrmChange.Undo
        override fun startingAt(time: Long) = Crm(value.copy(startedAtMs = time))
    }

    data class Task(val value: TodoOperation) : PendingAction {
        override val journal get() = Journal.TODO
        override val sessionId get() = value.sessionId
        override val undo get() = value.change is TodoChange.Undo
        override fun startingAt(time: Long) = Task(value.copy(startedAtMs = time))
    }

    data class Event(val value: CalendarOperation) : PendingAction {
        override val journal get() = Journal.CALENDAR
        override val sessionId get() = value.sessionId
        override val undo get() = value.change is CalendarChange.Undo
        override fun startingAt(time: Long) = Event(value.copy(startedAtMs = time))
    }
}

internal class RecordProblem(val explanation: String) : IllegalStateException()

internal fun PendingAction.recordCard(command: Command): ActionCard {
    fun card(title: String, vararg rows: CardRow) = ActionCard(null, title, rows.toList(), record = command)
    return when (this) {
        is PendingAction.Task -> value.change.card(command)
        is PendingAction.Event -> value.change.card(command)
        is PendingAction.Crm -> {
            val note = value.change as CrmChange.Note
            card("Заметка в CRM", CardRow("Клиент", "${note.clientName} №${note.clientId}"),
                CardRow("Дата", RuDates.display(note.date)), CardRow("Текст", note.note))
        }
        is PendingAction.Farm -> when (val change = value.change) {
            is FarmChange.NoteAdd -> card("Новая заметка", CardRow("Заголовок", change.title),
                CardRow("Дата", RuDates.display(change.date)), CardRow("Текст", change.note))
            is FarmChange.NoteEdit -> card("Изменить заметку №${change.before.id}",
                CardRow("Заголовок", change.title), CardRow("Дата", RuDates.display(change.date)),
                CardRow("Было", change.before.note), CardRow("Станет", change.note))
            is FarmChange.NoteDelete -> card("Удалить заметку №${change.before.id}",
                CardRow("Заголовок", change.before.title), CardRow("Дата", change.before.date),
                CardRow("Текст", change.before.note))
            else -> error("Ожидалась заметка")
        }
    }
}

internal data class Delivery(val id: String, val recovery: String, val journal: Journal = Journal.FARM)

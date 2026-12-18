package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Command
import java.time.LocalDate
import java.time.LocalTime

/** Номера выбирают объекты только внутри текущего проекта и указанного раздела. */
sealed interface ScheduleArgs : RecordArgs {
    sealed interface Read : ScheduleArgs
    data object Lists : Read
    data class Tasks(val date: LocalDate? = null, val query: String = "") : Read
    data class Events(val date: LocalDate) : Read

    sealed interface TaskWrite : ScheduleArgs
    data class TaskAdd(val listId: Long?, val title: String, val due: LocalDate?) : TaskWrite
    data class TaskDue(val taskId: Long, val due: LocalDate) : TaskWrite
    data class TaskDone(val taskId: Long, val done: Boolean) : TaskWrite

    sealed interface EventWrite : ScheduleArgs
    data class EventAdd(val title: String, val date: LocalDate, val time: LocalTime?) : EventWrite
    data class EventMove(val eventId: Long, val date: LocalDate, val time: LocalTime?) : EventWrite
    data class EventDelete(val eventId: Long) : EventWrite

    fun command(): Command {
        val name = when (this) {
            Lists -> "todo.lists.list"
            is Tasks -> "todo.tasks.list"
            is Events -> "calendar.events.list"
            is TaskAdd -> "todo.task.add"
            is TaskDue -> "todo.task.due"
            is TaskDone -> "todo.task.done"
            is EventAdd -> "calendar.event.add"
            is EventMove -> "calendar.event.move"
            is EventDelete -> "calendar.event.delete"
        }
        return Command(name, 1, if (this is Read) Access.READ else Access.WRITE, this)
    }

    fun valid(): Boolean {
        fun text(s: String) = s.isNotBlank() && s == s.trim() && s.length <= 200 &&
            s.none { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }
        fun day(d: LocalDate) = d.year in 1..9999
        fun minute(t: LocalTime?) = t == null || (t.second == 0 && t.nano == 0)
        return when (this) {
            Lists -> true
            is Tasks -> (date == null || day(date)) && (query.isEmpty() || text(query))
            is Events -> day(date)
            is TaskAdd -> (listId == null || listId > 0) && text(title) && (due == null || day(due))
            is TaskDue -> taskId > 0 && day(due)
            is TaskDone -> taskId > 0
            is EventAdd -> text(title) && day(date) && minute(time)
            is EventMove -> eventId > 0 && day(date) && minute(time)
            is EventDelete -> eventId > 0
        }
    }
}

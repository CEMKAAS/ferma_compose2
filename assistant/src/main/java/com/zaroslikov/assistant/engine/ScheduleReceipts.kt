package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarConflict
import com.zaroslikov.calendar.domain.CalendarOperation
import com.zaroslikov.calendar.domain.CalendarReceipt
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoConflict
import com.zaroslikov.todo.domain.repository.TodoOperation
import com.zaroslikov.todo.domain.repository.TodoReceipt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** После ошибки связи с БД читаем журнал той же БД. Повторной записи нет. */
private suspend fun <T> commitOnce(commit: suspend () -> T, receipt: suspend () -> T?): T = try {
    commit()
} catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    if (error is TodoConflict || error is CalendarConflict) throw error
    try {
        receipt()
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        throw UnknownOutcome()
    } ?: throw error
}

internal suspend fun ScheduleService.confirmTask(op: TodoOperation, id: Long, session: String, now: Long): Delivery {
    if (op.projectId != id || op.sessionId != session || now - op.startedAtMs !in 0L until 300_000L)
        throw TodoConflict()
    val result = commitOnce({ todoOps.commit(op) }, { todoOps.receipt(id, op.operationId) })
    val target = when (val change = op.change) {
        is TodoChange.Due -> change.taskId
        is TodoChange.Done -> change.taskId
        else -> null
    }
    if (result.operationId != op.operationId || result.tool != op.change.tool ||
        result.payloadHash != op.payloadHash() || result.originalId != (op.change as? TodoChange.Undo)?.originalId ||
        (target != null && target != result.taskId)) throw UnknownOutcome()
    return result.delivery(id)
}

internal suspend fun ScheduleService.confirmEvent(op: CalendarOperation, id: Long, session: String, now: Long): Delivery {
    if (op.projectId != id || op.sessionId != session || now - op.startedAtMs !in 0L until 300_000L)
        throw CalendarConflict()
    val result = commitOnce({ calendarOps.commit(op) }, { calendarOps.receipt(id, op.operationId) })
    val target = when (val change = op.change) {
        is CalendarChange.Move -> change.eventId
        is CalendarChange.Delete -> change.eventId
        else -> null
    }
    if (result.operationId != op.operationId || result.tool != op.change.tool ||
        result.payloadHash != op.payloadHash() || result.originalId != (op.change as? CalendarChange.Undo)?.originalId ||
        (target != null && target != result.eventId)) throw UnknownOutcome()
    return result.delivery(id)
}

internal fun TodoReceipt.delivery(project: Long): Delivery {
    if (projectId != project || taskId <= 0 || (originalId != null) != (tool == "todo.undo")) throw UnknownOutcome()
    val message = when (tool) {
        "todo.task.add" -> "Создана задача №$taskId."
        "todo.task.due" -> "Изменён срок задачи №$taskId."
        "todo.task.done" -> "Изменён статус задачи №$taskId."
        "todo.undo" -> "Отменено действие с задачей №$taskId."
        else -> throw UnknownOutcome()
    }
    return Delivery(operationId, message, Journal.TODO)
}

internal fun CalendarReceipt.delivery(project: Long): Delivery {
    if (projectId != project || eventId <= 0 || (originalId != null) != (tool == "calendar.undo")) throw UnknownOutcome()
    val message = when (tool) {
        "calendar.event.add" -> "Создано событие №$eventId."
        "calendar.event.move" -> "Перенесено событие №$eventId."
        "calendar.event.delete" -> "Удалено событие №$eventId."
        "calendar.undo" -> "Отменено действие с событием №$eventId."
        else -> throw UnknownOutcome()
    }
    return Delivery(operationId, message, Journal.CALENDAR)
}

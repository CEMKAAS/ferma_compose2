package com.zaroslikov.todo.data.room.repository

import android.os.SystemClock
import androidx.room.withTransaction
import com.zaroslikov.todo.data.room.database.TodoDatabase
import com.zaroslikov.todo.data.room.mapper.toDomain
import com.zaroslikov.todo.data.room.table.TodoOperationTable
import com.zaroslikov.todo.data.room.table.TodoTaskTable
import com.zaroslikov.todo.domain.model.TodoDefaultStatus
import com.zaroslikov.todo.domain.model.TodoRepeatPeriod
import com.zaroslikov.todo.domain.model.todoNowIso
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoConflict
import com.zaroslikov.todo.domain.repository.TodoOperation
import com.zaroslikov.todo.domain.repository.TodoOperationRepository
import com.zaroslikov.todo.domain.repository.TodoReceipt
import com.zaroslikov.todo.domain.repository.TodoTaskRepository
import com.zaroslikov.todo.domain.repository.todoHash
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

class TodoOperationRepositoryImpl @Inject constructor(
    private val db: TodoDatabase,
    private val tasks: TodoTaskRepository
) : TodoOperationRepository {
    private val dao = db.todoOperationDao()
    private val statuses = db.todoStatusDao()

    override suspend fun snapshot(projectId: Long, change: TodoChange): String =
        db.withTransaction { capture(projectId, change) }

    override suspend fun receipt(projectId: Long, operationId: String): TodoReceipt? =
        dao.find(operationId)?.takeIf { it.projectId == projectId }?.receipt()

    override suspend fun unreported(projectId: Long): List<TodoReceipt> =
        dao.unreported(projectId).map { it.receipt() }

    override suspend fun acknowledge(projectId: Long, operationId: String) {
        verify(dao.acknowledge(projectId, operationId) == 1)
    }

    override suspend fun commit(operation: TodoOperation): TodoReceipt = db.withTransaction {
        val hash = operation.payloadHash()
        val project = operation.projectId
        val change = operation.change
        dao.find(operation.operationId)?.let {
            verify(it.projectId == project && it.payloadHash == hash)
            return@withTransaction it.receipt()
        }
        verify(capture(project, change) == operation.snapshot)
        verifyFresh(operation)
        val destination = if (change is TodoChange.Add) dao.destination(project) else null
        val before = when (change) {
            is TodoChange.Due -> task(project, change.taskId)
            is TodoChange.Done -> task(project, change.taskId)
            else -> null
        }
        val id = when (change) {
            is TodoChange.Add -> {
                val id = tasks.quickAdd(change.listId, change.title, change.due?.toString())
                val inserted = task(project, id)
                verify(inserted.listId == change.listId && inserted.title == change.title &&
                    inserted.dueDate == change.due?.toString() && dao.destination(project) == change.listId &&
                    inserted.statusId == statuses.getDefault(project, TodoDefaultStatus.PLANNED)?.id)
                id
            }
            is TodoChange.Due -> {
                verify(dao.setDue(change.taskId, change.due.toString()) == 1)
                change.taskId
            }
            is TodoChange.Done -> {
                statuses.insertMissingDefaults(project)
                val code = if (change.done) TodoDefaultStatus.DONE else TodoDefaultStatus.PLANNED
                val status = statuses.getDefault(project, code) ?: throw TodoConflict()
                verify(status.isDone == change.done)
                verify(dao.setStatus(change.taskId, status.id, if (change.done) todoNowIso() else null) == 1)
                change.taskId
            }
            is TodoChange.Undo -> undo(project, dao.find(change.originalId) ?: throw TodoConflict())
        }
        val afterHash = when (change) {
            is TodoChange.Undo -> operation.snapshot
            else -> fingerprint(project, task(project, id))
        }
        val row = TodoOperationTable(
            operation.operationId, project, change.tool, hash, id, (change as? TodoChange.Undo)?.originalId,
            operation.snapshot, afterHash, before?.dueDate, before?.statusId, before?.completedAt, destination
        )
        verify(dao.record(row) > 0)
        verifyFresh(operation)
        row.receipt()
    }

    private suspend fun undo(project: Long, original: TodoOperationTable): Long {
        val id = original.taskId
        when (original.tool) {
            "todo.task.add" -> {
                verify(dao.deleteTask(id) == 1)
                db.todoListDao().setLastTaskDestination(project, original.previousDestination ?: 0L)
                verify(dao.destination(project) == original.previousDestination)
            }
            "todo.task.due" -> verify(dao.setDue(id, original.previousDue) == 1)
            "todo.task.done" -> verify(dao.setStatus(
                id, original.previousStatus ?: throw TodoConflict(), original.previousCompleted
            ) == 1)
            else -> throw TodoConflict()
        }
        if (original.tool != "todo.task.add") {
            verify(fingerprint(project, task(project, id)) == original.beforeHash)
        }
        return id
    }

    private suspend fun capture(project: Long, change: TodoChange): String {
        require(project > 0)
        return when (change) {
            is TodoChange.Add -> {
                require(change.listId > 0 && change.listTitle.isNotBlank())
                require(change.title.length in 1..200 && change.title == change.title.trim() &&
                    change.title.none { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' })
                require(change.due == null || change.due.year in 1..9999)
                val list = dao.listForProject(project, change.listId) ?: throw TodoConflict()
                verify(list.title == change.listTitle)
                val position = db.todoTaskDao().getMaxPosition(list.id, null)
                verify(position != Int.MAX_VALUE)
                todoHash(project, dao.generation(project), list.id, list.title, list.createdAt, position, dao.destination(project))
            }
            is TodoChange.Due -> {
                require(change.due.year in 1..9999)
                val task = task(project, change.taskId)
                verify(task.title == change.title && task.dueDate != change.due.toString())
                fingerprint(project, task)
            }
            is TodoChange.Done -> {
                val task = task(project, change.taskId)
                verify(task.title == change.title && status(project, task.statusId).isDone != change.done)
                fingerprint(project, task)
            }
            is TodoChange.Undo -> {
                val row = dao.find(change.originalId) ?: throw TodoConflict()
                verify(row.projectId == project && row.originalId == null && !dao.undone(row.operationId))
                val current = task(project, row.taskId)
                verify(fingerprint(project, current) == row.afterHash)
                if (row.tool == "todo.task.add") {
                    // Не удалять новые данные каскадом и не затирать следующий выбор списка.
                    verify(!dao.hasDependents(current.id) && dao.destination(project) == current.listId)
                    verify(!dao.hasNewerTask(project, current.id))
                    row.previousDestination?.let { verify(dao.listForProject(project, it) != null) }
                } else {
                    val previous = current.copy(
                        dueDate = row.previousDue, statusId = row.previousStatus ?: throw TodoConflict(),
                        completedAt = row.previousCompleted
                    )
                    verify(fingerprint(project, previous) == row.beforeHash)
                }
                todoHash(row.operationId, row.payloadHash, row.beforeHash, row.afterHash, row.previousDestination)
            }
        }
    }

    private suspend fun task(project: Long, id: Long): TodoTaskTable {
        val row = db.todoTaskDao().getTask(id) ?: throw TodoConflict()
        verify(id > 0 && db.todoTaskDao().getProjectId(id) == project)
        // Обычное завершение цепочки и генерация следующего повтора выходят за пределы карточки.
        verify(row.repeatPeriod == TodoRepeatPeriod.NONE && !row.recurrenceGenerated && !dao.linked(id))
        return row
    }

    private suspend fun status(project: Long, id: Long) =
        statuses.getStatus(id)?.takeIf { it.idPT == project } ?: throw TodoConflict()

    private suspend fun fingerprint(project: Long, task: TodoTaskTable): String {
        val list = dao.listForProject(project, task.listId) ?: throw TodoConflict()
        val status = status(project, task.statusId)
        return todoHash(project, dao.generation(project), list.title, list.createdAt, status.title, status.defaultCode?.code,
            status.isDone, Json.encodeToString(task.toDomain()))
    }

    private fun TodoOperationTable.receipt() =
        TodoReceipt(operationId, projectId, tool, payloadHash, taskId, originalId)

    private fun verifyFresh(operation: TodoOperation) {
        verify(SystemClock.elapsedRealtime() - operation.startedAtMs in 0L until 300_000L)
    }

    private fun verify(condition: Boolean) {
        if (!condition) throw TodoConflict()
    }
}

package com.zaroslikov.assistant.engine

import android.os.SystemClock
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.tools.ScheduleArgs
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.todo.domain.repository.TodoChange
import com.zaroslikov.todo.domain.repository.TodoOperation
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarOperation
import com.zaroslikov.crm.domain.repository.CrmChange
import com.zaroslikov.crm.domain.repository.CrmConflict
import com.zaroslikov.crm.domain.repository.CrmOperation
import com.zaroslikov.crm.domain.repository.CrmOperationRepository
import com.zaroslikov.crm.domain.repository.CrmReceipt
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.tools.FarmValidator
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmConflict
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmOperationRepository
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID
import javax.inject.Inject

/** Запрос дошёл до БД, но подтвердить результат пока не удалось. Повторять вставку нельзя. */
internal class UnknownOutcome : IllegalStateException()

/** Только приложение создаёт операции. Распознаватель не получает доступ к сессии, ID и журналу. */
class CommandExecutor internal constructor(
    private val repository: FarmOperationRepository,
    private val reader: RecordReader? = null,
    private val crm: CrmOperationRepository? = null,
    private val schedule: ScheduleService? = null,
    internal val now: () -> Long
) {
    @Inject constructor(repository: FarmOperationRepository, reader: RecordReader, crm: CrmOperationRepository,
                        schedule: ScheduleService) : this(repository, reader, crm, schedule, SystemClock::elapsedRealtime)

    internal constructor(repository: FarmOperationRepository, reader: RecordReader, crm: CrmOperationRepository) :
        this(repository, reader, crm, now = SystemClock::elapsedRealtime)

    internal constructor(repository: FarmOperationRepository) : this(repository, now = SystemClock::elapsedRealtime)

    internal val recordsAvailable get() = reader != null
    internal val journals get() = buildList {
        add(Journal.FARM)
        if (crm != null) add(Journal.CRM)
        if (schedule != null) {
            add(Journal.TODO)
            add(Journal.CALENDAR)
        }
    }

    internal suspend fun read(command: Command, project: ProjectContext): AssistantReply {
        require(RecordCommands.accepts(command))
        require(!project.archived && project.idPT > 0)
        return when (val args = command.arguments) {
            is ScheduleArgs.Read -> checkNotNull(schedule).read(project.idPT, args)
            is RecordArgs.Find -> checkNotNull(reader).read(args, project)
            else -> throw IllegalArgumentException()
        }
    }

    internal suspend fun prepareRecord(command: Command, project: ProjectContext, session: String): PendingAction {
        require(RecordCommands.accepts(command))
        if (project.archived) throw RecordProblem("Помощник недоступен в архивном проекте.")
        val source = checkNotNull(reader)
        val id = project.idPT
        val today = project.nlu.today
        suspend fun note(number: Long) = source.note(id, number)
            ?: throw RecordProblem("Заметка не найдена в этом проекте. Проверьте номер в списке заметок.")
        val change = when (val args = command.arguments) {
            is ScheduleArgs.TaskWrite -> return taskOperation(id, checkNotNull(schedule).taskChange(id, args), session)
            is ScheduleArgs.EventWrite -> return eventOperation(id, checkNotNull(schedule).eventChange(id, args), session)
            is RecordArgs.NoteAdd -> FarmChange.NoteAdd(args.title, args.text, today)
            is RecordArgs.NoteEdit -> {
                val before = note(args.number)
                if (before.note == args.text) throw RecordProblem("У заметки уже такой текст.")
                FarmChange.NoteEdit(before, before.title, args.text, today)
            }
            is RecordArgs.NoteDelete -> FarmChange.NoteDelete(note(args.number))
            is RecordArgs.ClientNote -> {
                val client = source.client(id, args.client)
                    ?: throw RecordProblem("Не удалось однозначно выбрать клиента. Укажите номер из списка «Покажи клиентов».")
                return crmOperation(id, CrmChange.Note(client.id, client.name, args.text, today), session)
            }
            else -> throw IllegalArgumentException()
        }
        return PendingAction.Farm(operation(FarmScope(id, project.currency), change, session))
    }

    private suspend fun crmOperation(id: Long, change: CrmChange, session: String): PendingAction.Crm {
        val snapshot = checkNotNull(crm).snapshot(id, change)
        return PendingAction.Crm(CrmOperation(UUID.randomUUID().toString(), session, id, change, snapshot, now()))
    }

    private suspend fun taskOperation(id: Long, change: TodoChange, session: String): PendingAction.Task {
        val snapshot = checkNotNull(schedule).todoOps.snapshot(id, change)
        return PendingAction.Task(TodoOperation(UUID.randomUUID().toString(), session, id, change, snapshot, now()))
    }

    private suspend fun eventOperation(id: Long, change: CalendarChange, session: String): PendingAction.Event {
        val snapshot = checkNotNull(schedule).calendarOps.snapshot(id, change)
        return PendingAction.Event(CalendarOperation(UUID.randomUUID().toString(), session, id, change, snapshot, now()))
    }

    internal suspend fun prepare(command: Command, project: ProjectContext, session: String): FarmOperation {
        val scope = FarmScope(project.idPT, project.currency)
        val change = FarmValidator.decode(command, scope, project.nlu.today)
        return operation(scope, change, session)
    }

    private suspend fun operation(scope: FarmScope, change: FarmChange, session: String): FarmOperation {
        val snapshot = repository.snapshot(scope, change)
        return FarmOperation(UUID.randomUUID().toString(), session, scope, change, snapshot, now())
    }

    internal suspend fun prepareUndo(original: PendingAction): PendingAction = when (original) {
        is PendingAction.Task -> with(original.value) {
            taskOperation(projectId, TodoChange.Undo(operationId), sessionId)
        }
        is PendingAction.Event -> with(original.value) {
            val previous = when (val action = change) {
                is CalendarChange.Move -> action.before
                is CalendarChange.Delete -> action.before
                else -> null
            }
            eventOperation(projectId, CalendarChange.Undo(operationId, previous), sessionId)
        }
        is PendingAction.Farm -> with(original.value) {
            PendingAction.Farm(operation(scope, FarmChange.Undo(operationId, change.previousNote), sessionId))
        }
        is PendingAction.Crm -> with(original.value) {
            crmOperation(projectId, CrmChange.Undo(operationId), sessionId)
        }
    }

    internal suspend fun confirm(action: PendingAction, projectId: Long, session: String): Delivery = when (action) {
        is PendingAction.Task -> checkNotNull(schedule).confirmTask(action.value, projectId, session, now())
        is PendingAction.Event -> checkNotNull(schedule).confirmEvent(action.value, projectId, session, now())
        is PendingAction.Farm -> confirmFarm(action.value, projectId, session).delivery()
        is PendingAction.Crm -> confirmCrm(action.value, projectId, session)
    }

    private suspend fun confirmCrm(op: CrmOperation, id: Long, session: String): Delivery {
        if (op.projectId != id || op.sessionId != session ||
            now() - op.startedAtMs !in 0L until 300_000L) throw CrmConflict()
        val repo = checkNotNull(crm)
        val result = try {
            repo.commit(op)
        } catch (conflict: CrmConflict) {
            throw conflict
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            try {
                repo.receipt(id, op.operationId)
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                throw UnknownOutcome()
            } ?: throw failure
        }
        if (result.projectId != id || result.operationId != op.operationId ||
            result.payloadHash != op.payloadHash() || result.tool != op.change.tool ||
            result.originalId != (op.change as? CrmChange.Undo)?.originalId ||
            (op.change as? CrmChange.Note)?.clientId?.let { it != result.clientId } == true
        ) throw UnknownOutcome()
        return result.delivery()
    }

    private suspend fun confirmFarm(operation: FarmOperation, projectId: Long, session: String): FarmReceipt {
        if (operation.scope.projectId != projectId || operation.sessionId != session ||
            now() - operation.startedAtMs !in 0L until 300_000L) throw FarmConflict()
        val receipt = try {
            repository.commit(operation)
        } catch (conflict: FarmConflict) {
            throw conflict
        } catch (failure: Exception) {
            // Отменённый экран не подтверждает доставку. При следующем открытии проверим журнал.
            currentCoroutineContext().ensureActive()
            try {
                repository.receipt(projectId, operation.operationId)
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                throw UnknownOutcome()
            } ?: throw failure
        }
        if (receipt.operationId != operation.operationId || receipt.projectId != projectId ||
            receipt.payloadHash != operation.payloadHash() || receipt.tool != operation.change.tool ||
            receipt.originalId != (operation.change as? FarmChange.Undo)?.originalId ||
            !receipt.hasResult()) throw UnknownOutcome()
        return receipt
    }

    internal suspend fun recover(projectId: Long, journal: Journal): List<Delivery> = when (journal) {
        Journal.TODO -> checkNotNull(schedule).todoOps.unreported(projectId).map { it.delivery(projectId) }
        Journal.CALENDAR -> checkNotNull(schedule).calendarOps.unreported(projectId).map { it.delivery(projectId) }
        Journal.CRM -> checkNotNull(crm).unreported(projectId).map {
            check(it.projectId == projectId)
            it.delivery()
        }
        Journal.FARM -> repository.unreported(projectId).map {
            check(it.projectId == projectId && it.hasResult())
            it.delivery()
        }
    }

    internal suspend fun acknowledge(projectId: Long, operationId: String, journal: Journal) {
        when (journal) {
            Journal.FARM -> repository.acknowledge(projectId, operationId)
            Journal.CRM -> checkNotNull(crm).acknowledge(projectId, operationId)
            Journal.TODO -> checkNotNull(schedule).todoOps.acknowledge(projectId, operationId)
            Journal.CALENDAR -> checkNotNull(schedule).calendarOps.acknowledge(projectId, operationId)
        }
    }

    private fun CrmReceipt.delivery(): Delivery {
        if (clientId <= 0 || interactionId <= 0 ||
            tool != (if (originalId == null) "crm.note.add" else "crm.undo")) throw UnknownOutcome()
        val verb = if (originalId == null) "сохранена" else "отменена"
        return Delivery(operationId, "По журналу CRM $verb заметка №$interactionId клиента №$clientId.", Journal.CRM)
    }

    private fun FarmReceipt.delivery(): Delivery {
        val item = when {
            noteId != null -> "заметка №$noteId"
            animalId != null -> "животное №$animalId"
            addId != null -> "продукция №$addId"
            saleId != null -> "продажа №$saleId"
            else -> "расход №$expenseId"
        }
        val verb = when {
            originalId != null -> "отменено действие с записью"
            tool == "farm.note.delete" -> "удалена запись"
            tool == "farm.note.edit" -> "изменена запись"
            else -> "сохранена запись"
        }
        return Delivery(operationId, "По журналу $verb «$item».")
    }

    private fun FarmReceipt.hasResult(): Boolean {
        val ids = listOfNotNull(addId, saleId, expenseId, animalId, countId, noteId)
        if (ids.isEmpty() || ids.any { it <= 0 }) return false
        return when (tool) {
            "farm.note.add", "farm.note.edit", "farm.note.delete" -> noteId != null && ids.size == 1
            "farm.production.add" -> addId != null && ids.size == 1
            "farm.sale.add" -> saleId != null && ids.size == 1
            "farm.expense.add" -> expenseId != null && ids.size == 1
            "farm.animal.add" -> animalId != null && countId != null && saleId == null && addId == null && noteId == null
            "farm.undo" -> originalId != null
            else -> false
        }
    }
}

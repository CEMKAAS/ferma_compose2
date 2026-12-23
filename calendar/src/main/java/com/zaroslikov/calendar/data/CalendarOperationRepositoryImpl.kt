package com.zaroslikov.calendar.data

import android.os.SystemClock
import androidx.room.withTransaction
import com.zaroslikov.calendar.domain.CalendarChange
import com.zaroslikov.calendar.domain.CalendarConflict
import com.zaroslikov.calendar.domain.CalendarDraft
import com.zaroslikov.calendar.domain.CalendarOperation
import com.zaroslikov.calendar.domain.CalendarOperationRepository
import com.zaroslikov.calendar.domain.CalendarReceipt
import com.zaroslikov.calendar.domain.CalendarRepeat
import com.zaroslikov.calendar.domain.calendarHash
import com.zaroslikov.calendar.domain.fingerprint
import javax.inject.Inject

internal class CalendarOperationRepositoryImpl @Inject constructor(
    private val db: CalendarDatabase
) : CalendarOperationRepository {
    private val dao = db.calendarDao()
    private val journal = db.operationDao()

    override suspend fun single(projectId: Long, eventId: Long): CalendarDraft? =
        db.withTransaction { readSingle(projectId, eventId) }

    private suspend fun readSingle(project: Long, id: Long): CalendarDraft? {
        val row = dao.getSeries(project, id) ?: return null
        if (row.repeatCode != CalendarRepeat.NONE.code || row.repeatUntil != null ||
            dao.getExceptions(id).isNotEmpty()) return null
        return row.toDraft().takeIf { it.toSeriesRow(project, id) == row }
    }

    override suspend fun receipt(projectId: Long, operationId: String): CalendarReceipt? =
        journal.find(operationId)?.takeIf { it.projectId == projectId }?.receipt()

    override suspend fun unreported(projectId: Long): List<CalendarReceipt> =
        journal.unreported(projectId).map { it.receipt() }

    override suspend fun acknowledge(projectId: Long, operationId: String) {
        verify(journal.acknowledge(projectId, operationId) == 1)
    }

    override suspend fun snapshot(projectId: Long, change: CalendarChange): String =
        db.withTransaction { prepare(projectId, change).snapshot }

    override suspend fun commit(operation: CalendarOperation): CalendarReceipt = db.withTransaction {
        val hash = operation.payloadHash()
        val project = operation.projectId
        journal.find(operation.operationId)?.let {
            verify(it.projectId == project && it.payloadHash == hash)
            return@withTransaction it.receipt()
        }
        val plan = prepare(project, operation.change)
        verify(plan.snapshot == operation.snapshot)
        verifyFresh(operation)
        val id = when {
            plan.after == null -> {
                verify(dao.deleteSeries(project, plan.id) == 1)
                verify(!journal.exists(plan.id))
                plan.id
            }
            plan.before == null -> {
                val inserted = dao.insertSeries(plan.after.toSeriesRow(project, plan.id))
                verify(inserted > 0 && (plan.id == 0L || inserted == plan.id))
                inserted
            }
            else -> {
                verify(dao.updateSeries(plan.after.toSeriesRow(project, plan.id)) == 1)
                plan.id
            }
        }
        if (plan.after != null) verify(readSingle(project, id) == plan.after)
        val row = CalendarOperationRow(
            operation.operationId, project, operation.change.tool, hash, id,
            (operation.change as? CalendarChange.Undo)?.originalId,
            plan.before?.fingerprint(), plan.after?.fingerprint()
        )
        verify(journal.record(row) > 0)
        verifyFresh(operation)
        row.receipt()
    }

    private data class Plan(
        val id: Long, val before: CalendarDraft?, val after: CalendarDraft?, val snapshot: String
    )

    private suspend fun prepare(project: Long, change: CalendarChange): Plan {
        require(project > 0)
        // Нулевой ключ — общая замена базы. Удаление проекта затрагивает только его карточки.
        val generation = journal.generation(project) ?: journal.generation(0)
        fun plan(id: Long, before: CalendarDraft?, after: CalendarDraft?, originalHash: String? = null): Plan {
            verify(before != after)
            listOfNotNull(before, after).forEach { draft ->
                require(draft.title.length in 1..200 && draft.title.none(Char::isISOControl))
                require(draft.date.year in 1..9999 && draft.time?.let { it.second == 0 && it.nano == 0 } != false)
                require(draft.repeat == CalendarRepeat.NONE && draft == draft.validated())
            }
            return Plan(id, before, after, calendarHash(
                project, generation, id, change.tool, change.version, before?.fingerprint(),
                after?.fingerprint(), originalHash
            ))
        }

        return when (change) {
            is CalendarChange.Add ->
                plan(0, null, CalendarDraft(change.title, change.date, change.time))
            is CalendarChange.Move -> {
                verify(change.eventId > 0 && change.title == change.before.title)
                verify(readSingle(project, change.eventId) == change.before)
                plan(change.eventId, change.before, change.before.copy(date = change.date, time = change.time))
            }
            is CalendarChange.Delete -> {
                verify(change.eventId > 0 && change.title == change.before.title)
                verify(readSingle(project, change.eventId) == change.before)
                plan(change.eventId, change.before, null)
            }
            is CalendarChange.Undo -> {
                val original = journal.find(change.originalId) ?: throw CalendarConflict()
                verify(original.projectId == project && original.originalId == null && !journal.undone(change.originalId))
                verify(original.beforeHash == change.before?.fingerprint())
                val current = readSingle(project, original.eventId)
                verify(current?.fingerprint() == original.afterHash)
                if (current == null) verify(!journal.exists(original.eventId))
                plan(original.eventId, current, change.before, original.payloadHash)
            }
        }
    }

    private fun CalendarOperationRow.receipt() =
        CalendarReceipt(operationId, projectId, tool, payloadHash, eventId, originalId)

    private fun verifyFresh(operation: CalendarOperation) =
        verify(SystemClock.elapsedRealtime() - operation.startedAtMs in 0L until 300_000L)

    private fun verify(valid: Boolean) {
        if (!valid) throw CalendarConflict()
    }
}

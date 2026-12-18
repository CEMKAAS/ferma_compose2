package com.zaroslikov.crm.data.room.repository

import android.os.SystemClock
import androidx.room.withTransaction
import com.zaroslikov.crm.data.room.database.CrmDatabase
import com.zaroslikov.crm.data.room.mapper.toDomain
import com.zaroslikov.crm.data.room.table.CrmClientTable
import com.zaroslikov.crm.data.room.table.CrmInteractionTable
import com.zaroslikov.crm.data.room.table.CrmOperationTable
import com.zaroslikov.crm.domain.model.CrmInteractionType
import com.zaroslikov.crm.domain.model.DomainCrmInteraction
import com.zaroslikov.crm.domain.repository.CrmChange
import com.zaroslikov.crm.domain.repository.CrmConflict
import com.zaroslikov.crm.domain.repository.CrmOperation
import com.zaroslikov.crm.domain.repository.CrmOperationRepository
import com.zaroslikov.crm.domain.repository.CrmReceipt
import com.zaroslikov.crm.domain.repository.crmHash
import javax.inject.Inject

class CrmOperationRepositoryImpl @Inject constructor(
    private val db: CrmDatabase
) : CrmOperationRepository {
    private val dao = db.crmOperationDao()

    override suspend fun getForActiveClient(
        idPT: Long, clientId: Long, limit: Int
    ): List<DomainCrmInteraction> = db.withTransaction {
        require(limit in 1..100)
        active(idPT, clientId)
        dao.recent(clientId, limit).map { it.toDomain() }
    }

    override suspend fun snapshot(projectId: Long, change: CrmChange): String =
        db.withTransaction { capture(projectId, change) }

    override suspend fun receipt(projectId: Long, operationId: String): CrmReceipt? =
        dao.find(operationId)?.takeIf { it.projectId == projectId }?.receipt()

    override suspend fun unreported(projectId: Long): List<CrmReceipt> =
        dao.unreported(projectId).map { it.receipt() }

    override suspend fun acknowledge(projectId: Long, operationId: String) {
        verify(dao.acknowledge(projectId, operationId) == 1)
    }

    override suspend fun commit(operation: CrmOperation): CrmReceipt = db.withTransaction {
        val hash = operation.payloadHash()
        val project = operation.projectId
        val change = operation.change
        dao.find(operation.operationId)?.let {
            verify(it.projectId == project && it.payloadHash == hash)
            return@withTransaction it.receipt()
        }
        verify(capture(project, change) == operation.snapshot)
        verify(SystemClock.elapsedRealtime() - operation.startedAtMs in 0L until 300_000L)
        val row = when (change) {
            is CrmChange.Note -> {
                val note = CrmInteractionTable(
                    clientId = change.clientId, type = CrmInteractionType.NOTE,
                    date = change.date.toString(), note = change.note
                )
                val id = db.crmInteractionDao().insertInteraction(note)
                verify(id > 0 && dao.note(change.clientId, id) == note.copy(id = id))
                CrmOperationTable(
                    operation.operationId, project, change.tool, hash, change.clientId, id, null,
                    note.copy(id = id).fingerprint(operation.snapshot)
                )
            }
            is CrmChange.Undo -> {
                val original = dao.find(change.originalId) ?: throw CrmConflict()
                verify(dao.delete(project, original.clientId, original.interactionId) == 1)
                CrmOperationTable(
                    operation.operationId, project, change.tool, hash, original.clientId,
                    original.interactionId, change.originalId, operation.snapshot
                )
            }
        }
        verify(dao.record(row) > 0)
        verify(SystemClock.elapsedRealtime() - operation.startedAtMs in 0L until 300_000L)
        row.receipt()
    }

    private suspend fun active(project: Long, clientId: Long): CrmClientTable =
        dao.active(project, clientId) ?: throw CrmConflict()

    private suspend fun capture(project: Long, change: CrmChange): String = when (change) {
        is CrmChange.Note -> {
            require(project > 0 && change.clientId > 0 && change.clientName.isNotBlank())
            require(change.note.length in 1..2000 && change.note.trim() == change.note && '\u0000' !in change.note)
            require(change.date.year in 1..9999)
            val client = active(project, change.clientId)
            verify(client.name == change.clientName)
            client.fingerprint()
        }
        is CrmChange.Undo -> {
            val original = dao.find(change.originalId) ?: throw CrmConflict()
            verify(original.projectId == project && original.tool == "crm.note.add" &&
                original.originalId == null && !dao.undone(change.originalId))
            val client = active(project, original.clientId)
            val note = dao.note(client.id, original.interactionId) ?: throw CrmConflict()
            verify(note.fingerprint(client.fingerprint()) == original.rowHash)
            crmHash(original.operationId, original.payloadHash, original.rowHash)
        }
    }

    private fun CrmClientTable.fingerprint() = crmHash(idPT, id, name, salesKey, source.code, createdDate)

    private fun CrmInteractionTable.fingerprint(clientHash: String) =
        crmHash(clientHash, id, clientId, type.code, date, note)

    private fun CrmOperationTable.receipt() =
        CrmReceipt(operationId, projectId, tool, payloadHash, clientId, interactionId, originalId)

    private fun verify(valid: Boolean) {
        if (!valid) throw CrmConflict()
    }
}

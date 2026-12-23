package com.zaroslikov.crm.domain.repository

import com.zaroslikov.crm.domain.model.DomainCrmInteraction
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.time.LocalDate

sealed interface CrmChange {
    val tool: String
    val version: Int get() = 1

    data class Note(
        val clientId: Long,
        val clientName: String,
        val note: String,
        val date: LocalDate
    ) : CrmChange {
        override val tool get() = "crm.note.add"
    }

    data class Undo(val originalId: String) : CrmChange {
        override val tool get() = "crm.undo"
    }
}

data class CrmOperation(
    val operationId: String,
    val sessionId: String,
    val projectId: Long,
    val change: CrmChange,
    val snapshot: String,
    val startedAtMs: Long
) {
    fun payloadHash(): String {
        require(operationId.isNotBlank() && operationId.length <= 128)
        require(sessionId.isNotBlank() && sessionId.length <= 128)
        require(projectId > 0 && startedAtMs >= 0 && snapshot.length == 64)
        val arguments = when (change) {
            is CrmChange.Note -> crmHash(change.clientId, change.clientName, change.note, change.date)
            is CrmChange.Undo -> {
                require(change.originalId != operationId)
                crmHash(change.originalId)
            }
        }
        return crmHash(operationId, sessionId, projectId, change.tool, change.version, arguments, snapshot, startedAtMs)
    }
}

internal fun crmHash(vararg fields: Any): String {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        for (field in fields) {
            val data = field.toString().toByteArray(Charsets.UTF_8)
            out.writeInt(data.size)
            out.write(data)
        }
    }
    return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") {
        (it.toInt() and 255).toString(16).padStart(2, '0')
    }
}

data class CrmReceipt(
    val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val clientId: Long,
    val interactionId: Long,
    val originalId: String? = null
)

class CrmConflict : IllegalStateException()

interface CrmOperationRepository {
    suspend fun getForActiveClient(idPT: Long, clientId: Long, limit: Int): List<DomainCrmInteraction>
    suspend fun snapshot(projectId: Long, change: CrmChange): String
    suspend fun commit(operation: CrmOperation): CrmReceipt
    suspend fun receipt(projectId: Long, operationId: String): CrmReceipt?
    suspend fun unreported(projectId: Long): List<CrmReceipt>
    suspend fun acknowledge(projectId: Long, operationId: String)
}

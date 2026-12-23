package com.zaroslikov.todo.domain.repository

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.time.LocalDate

sealed interface TodoChange {
    val tool: String
    val version: Int get() = 1

    data class Add(val listId: Long, val listTitle: String, val title: String, val due: LocalDate?) : TodoChange {
        override val tool get() = "todo.task.add"
    }

    data class Due(val taskId: Long, val title: String, val due: LocalDate) : TodoChange {
        override val tool get() = "todo.task.due"
    }

    data class Done(val taskId: Long, val title: String, val done: Boolean) : TodoChange {
        override val tool get() = "todo.task.done"
    }

    data class Undo(val originalId: String) : TodoChange {
        override val tool get() = "todo.undo"
    }
}

data class TodoOperation(
    val operationId: String,
    val sessionId: String,
    val projectId: Long,
    val change: TodoChange,
    val snapshot: String,
    val startedAtMs: Long
) {
    fun payloadHash(): String {
        require(operationId.isNotBlank() && operationId.length <= 128)
        require(sessionId.isNotBlank() && sessionId.length <= 128)
        require(projectId > 0 && startedAtMs >= 0 && snapshot.length == 64)
        val args = when (change) {
            is TodoChange.Add -> todoHash(change.listId, change.listTitle, change.title, change.due)
            is TodoChange.Due -> todoHash(change.taskId, change.title, change.due)
            is TodoChange.Done -> todoHash(change.taskId, change.title, change.done)
            is TodoChange.Undo -> {
                require(operationId != change.originalId)
                todoHash(change.originalId)
            }
        }
        return todoHash(operationId, sessionId, projectId, change.tool, change.version, args, snapshot, startedAtMs)
    }
}

internal fun todoHash(vararg fields: Any?): String {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        for (field in fields) {
            val data = field?.toString()?.toByteArray(Charsets.UTF_8)
            out.writeInt(data?.size ?: -1)
            if (data != null) out.write(data)
        }
    }
    return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") {
        (it.toInt() and 255).toString(16).padStart(2, '0')
    }
}

data class TodoReceipt(
    val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val taskId: Long,
    val originalId: String? = null
)

class TodoConflict : IllegalStateException()

interface TodoOperationRepository {
    suspend fun snapshot(projectId: Long, change: TodoChange): String
    suspend fun commit(operation: TodoOperation): TodoReceipt
    suspend fun receipt(projectId: Long, operationId: String): TodoReceipt?
    suspend fun unreported(projectId: Long): List<TodoReceipt>
    suspend fun acknowledge(projectId: Long, operationId: String)
}

package com.zaroslikov.calendar.domain

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime

sealed interface CalendarChange {
    val tool: String
    val version: Int get() = 1

    data class Add(val title: String, val date: LocalDate, val time: LocalTime?) : CalendarChange {
        override val tool get() = "calendar.event.add"
    }

    data class Move(
        val eventId: Long, val title: String, val date: LocalDate, val time: LocalTime?,
        val before: CalendarDraft
    ) : CalendarChange {
        override val tool get() = "calendar.event.move"
    }

    data class Delete(val eventId: Long, val title: String, val before: CalendarDraft) : CalendarChange {
        override val tool get() = "calendar.event.delete"
    }

    // Исходный текст остаётся в живой сессии. Журнал хранит только его отпечаток.
    data class Undo(val originalId: String, val before: CalendarDraft? = null) : CalendarChange {
        override val tool get() = "calendar.undo"
    }
}

data class CalendarOperation(
    val operationId: String,
    val sessionId: String,
    val projectId: Long,
    val change: CalendarChange,
    val snapshot: String,
    val startedAtMs: Long
) {
    fun payloadHash(): String {
        require(operationId.isNotBlank() && operationId.length <= 128)
        require(sessionId.isNotBlank() && sessionId.length <= 128)
        require(projectId > 0 && startedAtMs >= 0 && snapshot.length == 64)
        val args = when (change) {
            is CalendarChange.Add -> calendarHash(change.title, change.date, change.time)
            is CalendarChange.Move -> calendarHash(
                change.eventId, change.title, change.date, change.time, change.before.fingerprint()
            )
            is CalendarChange.Delete -> calendarHash(change.eventId, change.title, change.before.fingerprint())
            is CalendarChange.Undo -> {
                require(change.originalId != operationId)
                calendarHash(change.originalId, change.before?.fingerprint())
            }
        }
        return calendarHash(operationId, sessionId, projectId, change.tool, change.version, args, snapshot, startedAtMs)
    }
}

internal fun CalendarDraft.fingerprint() = calendarHash(title, date, time, note, repeat.code, repeatUntil)

internal fun calendarHash(vararg fields: Any?): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in fields) {
        val bytes = field?.toString()?.encodeToByteArray(throwOnInvalidSequence = true)
        digest.update(ByteBuffer.allocate(4).putInt(bytes?.size ?: -1).array())
        if (bytes != null) digest.update(bytes)
    }
    return digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

data class CalendarReceipt(
    val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val eventId: Long,
    val originalId: String? = null
)

class CalendarConflict : IllegalStateException()

interface CalendarOperationRepository {
    suspend fun single(projectId: Long, eventId: Long): CalendarDraft?
    suspend fun snapshot(projectId: Long, change: CalendarChange): String
    suspend fun commit(operation: CalendarOperation): CalendarReceipt
    suspend fun receipt(projectId: Long, operationId: String): CalendarReceipt?
    suspend fun unreported(projectId: Long): List<CalendarReceipt>
    suspend fun acknowledge(projectId: Long, operationId: String)
}

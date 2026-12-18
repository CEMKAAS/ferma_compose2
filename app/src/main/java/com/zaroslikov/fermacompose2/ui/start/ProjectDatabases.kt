package com.zaroslikov.fermacompose2.ui.start

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** До замены всех разделов нельзя открывать проект с повторно использованным номером. */
internal class RestoreGuard(private val marker: File) {
    enum class State { READY, IMPORTING, INTERRUPTED }

    private val current = MutableStateFlow(if (marker.exists()) State.INTERRUPTED else State.READY)
    val state = current.asStateFlow()

    suspend fun <T> restore(block: suspend (markPending: () -> Unit) -> T): T {
        val prior = current.value
        check(prior != State.IMPORTING && current.compareAndSet(prior, State.IMPORTING))
        try {
            val result = block { check(marker.createNewFile() || marker.isFile) }
            check(marker.delete())
            return result
        } finally {
            current.value = if (marker.exists()) State.INTERRUPTED else State.READY
        }
    }
}

internal class StaleSection(cause: Throwable) : IllegalStateException(cause)

/** После замены проектов не оставляем прежние данные при совпадении номеров проектов. */
internal suspend fun replaceOrClear(clear: suspend () -> Unit, replace: suspend () -> Unit) {
    try {
        replace()
    } catch (error: Exception) {
        try {
            clear()
        } catch (clearError: Exception) {
            error.addSuppressed(clearError)
            throw StaleSection(error)
        }
        throw error
    }
}

/** Сбой одной базы не отменяет работу с остальными. Вызывается после изменения основной БД. */
internal suspend fun updateSeparateDatabases(
    calendar: suspend () -> Unit,
    crm: suspend () -> Unit,
    todo: suspend () -> Unit,
): List<String> {
    val failed = mutableListOf<String>()
    for ((section, update) in listOf("Календарь" to calendar, "CRM" to crm, "Задачи" to todo)) {
        try {
            update()
        } catch (error: StaleSection) {
            throw error
        } catch (_: Exception) {
            failed += section
        }
    }
    return failed
}

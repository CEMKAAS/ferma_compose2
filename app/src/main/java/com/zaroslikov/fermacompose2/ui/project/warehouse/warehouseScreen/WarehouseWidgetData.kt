package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.table.DomainRecyclingWithProducts
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.readyDateTime
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.remainingLabel
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.toRecyclingItem
import com.zaroslikov.todo.domain.model.DomainTodoProjectTask
import com.zaroslikov.todo.domain.model.TodoSmartList
import com.zaroslikov.todo.domain.model.todoSmartCount
import com.zaroslikov.todo.domain.model.todoSmartSections
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

internal data class WarehouseWidgetRecords(
    val recyclingCount: Int = 0,
    val recycling: List<WidgetRecycling> = emptyList(),
    val tasksCount: Int = 0,
    val tasksToday: Int = 0,
    val tasks: List<WidgetTask> = emptyList(),
    val notesCount: Int = 0,
    val notes: List<WidgetNote> = emptyList(),
)

internal data class WidgetRecycling(
    val title: String,
    val ready: String,
    val remaining: String,
    val progress: Float?,
)

internal data class WidgetTask(val title: String, val time: String)
internal data class WidgetNote(val title: String, val date: String)

private val readyFormat = DateTimeFormatter.ofPattern("HH:mm, dd.MM")
private val noteFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu")
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))

internal fun buildWarehouseWidgetRecords(
    recycling: List<DomainRecyclingWithProducts>,
    tasks: List<DomainTodoProjectTask>,
    notes: List<DomainNoteTable>,
    now: LocalDateTime,
): WarehouseWidgetRecords {
    val active = recycling.filter { batch ->
        !batch.isInterrupted && batch.products.any { !it.isCompleted }
    }
    val today = todoSmartSections(tasks, TodoSmartList.TODAY, now).firstOrNull()?.tasks.orEmpty()
    return WarehouseWidgetRecords(
        recyclingCount = active.size,
        recycling = active.nearestProducts(now),
        tasksCount = todoSmartCount(tasks, TodoSmartList.ALL, now),
        tasksToday = today.size,
        tasks = today.take(3).map { with(it.item.task) { WidgetTask(title, dueTime.orEmpty()) } },
        notesCount = notes.size,
        notes = notes.latestNotes(now.toLocalDate()),
    )
}

private fun List<DomainRecyclingWithProducts>.nearestProducts(now: LocalDateTime): List<WidgetRecycling> =
    asSequence().flatMap { batch ->
        batch.products.asSequence().filterNot { it.isCompleted }.map { product ->
            // Некорректный срок одной позиции не должен скрывать остальные продукты партии.
            val ready = try { product.readyDateTime() } catch (_: DateTimeException) { null }
            Triple(batch, product, ready)
        }
    }.sortedBy { it.third ?: LocalDateTime.MAX }.take(2).map { (batch, product, ready) ->
        val item = if (ready == null) null else try {
            batch.copy(products = listOf(product)).toRecyclingItem(now).products.single()
        } catch (_: DateTimeException) {
            null
        }
        WidgetRecycling(
            title = product.title,
            ready = ready?.format(readyFormat) ?: "Без срока",
            remaining = item?.minutesLeft?.remainingLabel()?.replaceFirst("Осталось ", "Ещё ").orEmpty(),
            progress = item?.progress,
        )
    }.toList()

private fun List<DomainNoteTable>.latestNotes(today: LocalDate): List<WidgetNote> =
    map { note ->
        val date = try {
            LocalDate.parse(note.date, noteFormat)
        } catch (_: DateTimeParseException) {
            null
        }
        note to date
    }.sortedWith(compareByDescending<Pair<DomainNoteTable, LocalDate?>> { it.second }.thenByDescending { it.first.id })
        .take(3)
        .map { (note, date) ->
            WidgetNote(
                title = note.title.ifBlank { note.note.trim().lineSequence().first() },
                date = when (date) {
                    today -> "Сегодня"
                    today.minusDays(1) -> "Вчера"
                    else -> date?.format(shortDate).orEmpty()
                },
            )
        }

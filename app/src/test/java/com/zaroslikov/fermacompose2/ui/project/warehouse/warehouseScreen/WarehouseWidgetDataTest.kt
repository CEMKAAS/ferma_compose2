package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainRecyclingWithProducts
import com.zaroslikov.todo.domain.model.DomainTodoProjectTask
import com.zaroslikov.todo.domain.model.DomainTodoStatus
import com.zaroslikov.todo.domain.model.DomainTodoTask
import com.zaroslikov.todo.domain.model.DomainTodoTaskItem
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WarehouseWidgetDataTest {
    private val now = LocalDateTime.of(2026, 12, 26, 10, 0)

    @Test
    fun invalidDeadlineDoesNotRemoveOtherProductsOrReportCompletion() {
        val mixed = batch(product("Сыр", 10).copy(readyMonth = 15), product("Масло", 12))
        val result = buildWarehouseWidgetRecords(listOf(mixed), emptyList(), emptyList(), now)
        assertEquals(listOf("Масло", "Сыр"), result.recycling.map { it.title })
        assertEquals("Без срока", result.recycling.last().ready)
        assertEquals(null, result.recycling.last().progress)
    }

    @Test
    fun showsNearestUnfinishedProductsButCountsActiveBatches() {
        val active = batch(product("Сыр", 18), product("Творог", 12), product("Йогурт", 13, 37))
        val done = batch(product("Готово", 10).copy(isCompleted = true))
        val stopped = batch(product("Прервано", 11)).copy(interruptedByEvent = true)
        val result = buildWarehouseWidgetRecords(listOf(done, active, stopped), emptyList(), emptyList(), now)
        assertEquals(1, result.recyclingCount)
        assertEquals(listOf("Творог", "Йогурт"), result.recycling.map { it.title })
        assertEquals("12:00, 26.12", result.recycling.first().ready)
        assertEquals(0.5f, result.recycling.first().progress!!, 0.001f)
        assertEquals("Ещё 3 ч 37 мин", result.recycling.last().remaining)
    }

    @Test
    fun progressReflectsCurrentMinuteAndDoesNotCompleteManualReceipt() {
        val active = listOf(batch(product("Творог", 12).copy(manualReceipt = true)))
        fun at(hour: Int) = buildWarehouseWidgetRecords(active, emptyList(), emptyList(), now.withHour(hour))
        assertEquals(0f, at(7).recycling.single().progress)
        assertEquals(0.75f, at(11).recycling.single().progress)
        assertEquals(1f, at(13).recycling.single().progress)
        assertEquals(1, at(13).recyclingCount)
    }

    @Test
    fun todayUsesSmartListOrderAndFiltersWithoutTruncatingCounts() {
        val tasks = listOf(
            task(1, "18:00"), task(2, "10:00"), task(3, null), task(4, "12:00"),
            task(5, "08:00", done = true), task(6, "07:00", date = "2026-12-27"),
        )
        val result = buildWarehouseWidgetRecords(emptyList(), tasks, emptyList(), now)
        assertEquals(5, result.tasksCount)
        assertEquals(4, result.tasksToday)
        assertEquals(listOf("", "10:00", "12:00"), result.tasks.map { it.time })
        assertEquals(listOf("3", "2", "4"), result.tasks.map { it.title })
    }

    @Test
    fun latestNotesUseRealDatesAndNeverInventATime() {
        val notes = listOf(
            DomainNoteTable(1, title = "Старая", date = "24.12.2026"),
            DomainNoteTable(2, note = "Без заголовка\nТекст", date = "26.12.2026"),
            DomainNoteTable(3, title = "Вчерашняя", date = "25.12.2026"),
            DomainNoteTable(4, title = "Без даты"),
        )
        val result = buildWarehouseWidgetRecords(emptyList(), emptyList(), notes, now)
        assertEquals(4, result.notesCount)
        assertEquals(listOf("Сегодня", "Вчера", "24 дек."), result.notes.map { it.date })
        assertEquals("Без заголовка", result.notes.first().title)
    }

    @Test
    fun sameDayNotesShowNewestIdFirstAndRollOverAtMidnight() {
        val notes = listOf(
            DomainNoteTable(1, title = "Раньше", date = "26.12.2026"),
            DomainNoteTable(2, title = "Позже", date = "26.12.2026"),
        )
        val result = buildWarehouseWidgetRecords(emptyList(), emptyList(), notes, now.plusDays(1))
        assertEquals(listOf("Позже", "Раньше"), result.notes.map { it.title })
        assertEquals("Вчера", result.notes.first().date)
    }

    private fun batch(vararg products: DomainRecyclingProduct) = DomainRecyclingWithProducts(
        DomainRecycling(day = 26, month = 12, year = 2026, startHour = 8, idPT = 1),
        products.toList(), emptyList(),
    )

    private fun product(title: String, hour: Int, minute: Int = 0) = DomainRecyclingProduct(
        title = title, count = 1.0, countSuffix = Suffix.KILOGRAM, idPT = 1,
        readyDay = 26, readyMonth = 12, readyYear = 2026, readyHour = hour, readyMinute = minute,
    )

    private fun task(id: Long, time: String?, done: Boolean = false, date: String = "2026-12-26") =
        DomainTodoProjectTask(
            item = DomainTodoTaskItem(
                task = DomainTodoTask(
                    id = id, title = id.toString(), listId = 1, statusId = 1, dueDate = date, dueTime = time,
                ),
                status = DomainTodoStatus(idPT = 1, title = "Статус", isDone = done),
            ),
            listTitle = "Список", listColorIndex = 0,
        )
}

package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Proposal
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.runBlocking
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.tools.ScheduleArgs
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleParserTest {
    private val today = LocalDate.of(2028, 2, 28)
    private val tomorrow = today.plusDays(1)

    @Test fun restoredSaleKeepsItsDayButNewRequestsUseTodaysDate() = runBlocking {
        val context = NluContext(productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES)), today = today)
        val first = FarmDialogue()
        first.turn("Продал 10 яиц", context)
        val chat = FarmDialogue()
        assertTrue(chat.session.restore(0, first.session.state, null))
        val later = context.copy(today = tomorrow)
        val report = chat.turn("Сколько продано за сегодня", later).command as ParsedCommand.Analysis
        assertEquals(tomorrow, report.period.begin)
        suspend fun record(text: String) = chat.submit(text, { later }, renderRecord = { command, _ ->
            command.arguments
        }) { _, _ -> error("Ожидалась команда календаря") }
        assertEquals(ScheduleArgs.Events(tomorrow), record("Календарь на сегодня"))
        val sale = chat.turn("По 12 рублей", later).command as ParsedCommand.AddSale
        assertEquals(today, sale.date)
        assertEquals(ScheduleArgs.TaskAdd(null, "Корм", tomorrow.plusDays(1)),
            record("Добавь задачу на завтра: Корм"))
    }

    private fun command(text: String) = (ScheduleParser.parse(text, today) as Proposal.Suggest).command.also {
        assertTrue(RecordCommands.accepts(it))
    }

    @Test fun lookupUsesProjectDateAndNeverGrantsWriteAccess() {
        assertEquals(ScheduleArgs.Lists, command("Покажи списки задач").arguments)
        assertEquals(ScheduleArgs.Tasks(tomorrow, "сено"), command("Задачи на завтра: сено").arguments)
        assertEquals(ScheduleArgs.Events(today), command("Календарь").arguments)
        val read = command("покажи события 29.02.2028")
        assertEquals(ScheduleArgs.Events(tomorrow), read.arguments)
        assertEquals(Access.READ, read.access)
        assertFalse(RecordCommands.accepts(read.copy(access = Access.WRITE)))
    }

    @Test fun writesKeepIdsTimeAndLiteralTitles() {
        assertEquals(ScheduleArgs.TaskAdd(4, "Продал молоко", tomorrow),
            command("Добавь задачу в список №4 на завтра: Продал молоко").arguments)
        assertEquals(ScheduleArgs.TaskAdd(null, "Корм", null), command("Создай задачу: Корм").arguments)
        assertEquals(ScheduleArgs.TaskDue(5, tomorrow), command("Перенеси задачу №5 на 29.02.2028").arguments)
        assertEquals(ScheduleArgs.TaskDone(2, true), command("Заверши задачу №2").arguments)
        assertEquals(ScheduleArgs.TaskDone(2, false), command("Верни в планы задачу 2").arguments)
        assertEquals(ScheduleArgs.EventAdd("Удали задачу", tomorrow, LocalTime.of(9, 30)),
            command("Добавь событие завтра в 9:30: Удали задачу").arguments)
        assertEquals(ScheduleArgs.EventMove(7, today.plusDays(2), null),
            command("Перенеси событие №7 на послезавтра").arguments)
        val delete = command("Удали событие №7")
        assertEquals(ScheduleArgs.EventDelete(7), delete.arguments)
        assertFalse(RecordCommands.accepts(delete.copy(version = 2)))
        assertFalse(RecordCommands.accepts(delete.copy(name = "todo.task.done")))
    }

    @Test fun unsafeAndIncompleteFormsCannotBecomeFarmWrites() {
        listOf("Не добавь задачу: Продал 2 яйца", "Удали все события", "Заверши задачу CRM №4",
            "Перенеси событие 1 на 29.02.2027", "Добавь событие сегодня в 24:00: Сено",
            "Перенеси задачу 5 на завтра и продай молоко", "Добавь задачу в список 0: сено",
            "Добавь задачу в список 99999999999999999999999: сено", "Добавь задачу: " + "а".repeat(201),
            "Добавь событие сегодня: x\u202Ey", "Заверши задачу №0", "Удали событие №1 и №2"
        ).forEach { assertTrue(it, ScheduleParser.parse(it, today) is Proposal.Refuse) }
        assertNull(ScheduleParser.parse("Продал 10 яиц", today))
    }
}

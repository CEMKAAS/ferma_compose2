package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Proposal
import com.zaroslikov.assistant.tools.ScheduleArgs
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/** Разбираем всю команду. После двоеточия — только название или строка поиска. */
internal object ScheduleParser {
    private const val DAY = """(сегодня|завтра|послезавтра|вчера|\d{2}\.\d{2}\.\d{4})"""
    private const val TIME = """(?: в (\d{1,2}:\d{2}))?"""
    private const val ID = """№?\s*(\d+)"""
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private fun form(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    private val lists = form("(?:покажи )?списки задач")
    private val tasks = form("""(?:(?:покажи|найди) )?задачи(?: (?:на )?$DAY)?(?::\s*(.+))?""")
    private val events = form("""(?:покажи )?(?:события|календарь)(?: (?:на )?$DAY)?""")
    private val addTask = form("""(?:добавь|запиши|создай) задачу(?: в список $ID)?(?: (?:на )?$DAY)?:\s*(.+)""")
    private val due = form("перенеси задачу $ID на $DAY")
    private val done = form("(заверши|выполни|открой заново|верни в планы) задачу $ID")
    private val addEvent = form("""(?:добавь|запиши|создай) событие (?:на )?$DAY$TIME:\s*(.+)""")
    private val moveEvent = form("перенеси событие $ID на $DAY$TIME")
    private val delete = form("удали событие $ID")
    private val reserved = form("""(?<!\p{L})(?:задач[а-яё]*|событи[а-яё]*|календар[а-яё]*|todo)(?!\p{L})""")
    private val invalid = Proposal.Refuse(
        "Уточните одну команду. Например, «покажи задачи», «перенеси задачу №3 на завтра» " +
            "или «добавь событие завтра в 09:00: Ветеринар». Даты можно писать в формате ДД.ММ.ГГГГ."
    )

    fun parse(text: String, today: LocalDate): Proposal? {
        if (!reserved.containsMatchIn(text)) return null
        fun day(value: String) = when (value.lowercase()) {
            "сегодня", "" -> today
            "завтра" -> today.plusDays(1)
            "послезавтра" -> today.plusDays(2)
            "вчера" -> today.minusDays(1)
            else -> LocalDate.parse(value, dateFormat)
        }
        fun time(value: String) = value.ifEmpty { null }?.let { LocalTime.parse(it.padStart(5, '0')) }
        fun suggest(args: ScheduleArgs) = if (args.valid()) Proposal.Suggest(args.command()) else invalid
        try {
            if (lists.matches(text)) return suggest(ScheduleArgs.Lists)
            tasks.matchEntire(text)?.destructured?.let { (date, query) ->
                return suggest(ScheduleArgs.Tasks(date.takeIf { it.isNotEmpty() }?.let(::day), query.trim()))
            }
            events.matchEntire(text)?.destructured?.let { (date) -> return suggest(ScheduleArgs.Events(day(date))) }
            addTask.matchEntire(text)?.destructured?.let { (id, date, title) ->
                val list = if (id.isEmpty()) null else id.toLongOrNull() ?: return invalid
                return suggest(ScheduleArgs.TaskAdd(list, title.trim(), date.takeIf { it.isNotEmpty() }?.let(::day)))
            }
            due.matchEntire(text)?.destructured?.let { (id, date) ->
                return suggest(ScheduleArgs.TaskDue(id.toLongOrNull() ?: return invalid, day(date)))
            }
            done.matchEntire(text)?.destructured?.let { (verb, id) ->
                return suggest(ScheduleArgs.TaskDone(id.toLongOrNull() ?: return invalid,
                    verb.lowercase() in setOf("заверши", "выполни")))
            }
            addEvent.matchEntire(text)?.destructured?.let { (date, clock, title) ->
                return suggest(ScheduleArgs.EventAdd(title.trim(), day(date), time(clock)))
            }
            moveEvent.matchEntire(text)?.destructured?.let { (id, date, clock) ->
                return suggest(ScheduleArgs.EventMove(id.toLongOrNull() ?: return invalid, day(date), time(clock)))
            }
            delete.matchEntire(text)?.destructured?.let { (id) ->
                return suggest(ScheduleArgs.EventDelete(id.toLongOrNull() ?: return invalid))
            }
        } catch (_: DateTimeException) {
            return invalid
        }
        return invalid
    }
}

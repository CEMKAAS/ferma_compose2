package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Arguments
import com.zaroslikov.assistant.core.Command

/** Номер из реплики — только критерий поиска в текущем проекте. */
sealed interface RecordArgs : Arguments {
    data class Find(val group: Group, val query: String = "") : RecordArgs
    data class NoteAdd(val title: String, val text: String) : RecordArgs
    data class NoteEdit(val number: Long, val text: String) : RecordArgs
    data class NoteDelete(val number: Long) : RecordArgs
    data class ClientNote(val client: String, val text: String) : RecordArgs

    enum class Group(val tool: String) {
        NOTES("farm.notes.list"), NOTE("farm.note.get"),
        CLIENTS("crm.clients.list"), CLIENT("crm.client.get"),
        PRODUCTION("farm.production.list"), SALES("farm.sales.list"),
        EXPENSES("farm.expenses.list"), WRITE_OFF("farm.writeoff.list"),
        MOVEMENTS("farm.movements.list")
    }
}

object RecordCommands {
    fun command(args: RecordArgs): Command {
        val name = when (args) {
            is ScheduleArgs -> return args.command()
            is RecordArgs.Find -> args.group.tool
            is RecordArgs.NoteAdd -> "farm.note.add"
            is RecordArgs.NoteEdit -> "farm.note.edit"
            is RecordArgs.NoteDelete -> "farm.note.delete"
            is RecordArgs.ClientNote -> "crm.note.add"
        }
        return Command(name, 1, if (args is RecordArgs.Find) Access.READ else Access.WRITE, args)
    }

    fun accepts(command: Command): Boolean {
        val args = command.arguments as? RecordArgs ?: return false
        if (command.copy(origins = emptyMap()) != command(args)) return false
        fun valid(value: String, limit: Int = 500) = value.length in 1..limit && value == value.trim() &&
            value.none { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }
        return when (args) {
            is ScheduleArgs -> args.valid()
            is RecordArgs.Find -> when (args.group) {
                RecordArgs.Group.NOTE -> (args.query.toLongOrNull() ?: 0) > 0
                RecordArgs.Group.CLIENT -> valid(args.query, 150)
                else -> args.query.isEmpty() || valid(args.query, 150)
            }
            is RecordArgs.NoteAdd -> valid(args.title, 100) && valid(args.text)
            is RecordArgs.NoteEdit -> args.number > 0 && valid(args.text)
            is RecordArgs.NoteDelete -> args.number > 0
            is RecordArgs.ClientNote -> valid(args.client, 150) && valid(args.text)
        }
    }
}

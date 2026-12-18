package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Proposal
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordArgs.Group
import com.zaroslikov.assistant.tools.RecordCommands

/** Строгие формы до общего классификатора. Текст за двоеточием остаётся данными. */
internal object RecordParser {
    private val create = Regex("""(?:добавь|запиши|создай) заметку(?: ([^:]+))?:\s*(.+)""", RegexOption.IGNORE_CASE)
    private val edit = Regex("""(?:измени|исправь) заметку №?\s*(\d+):\s*(.+)""", RegexOption.IGNORE_CASE)
    private val delete = Regex("""удали заметку №?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val customer = Regex("""(?:(?:добавь|запиши) заметку|заметка) клиенту ([^:]+):\s*(.+)""", RegexOption.IGNORE_CASE)
    private val detail = Regex("""(?:покажи )?заметк[ау] №?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val client = Regex("""(?:покажи )?клиент(?:а)? (.+)""", RegexOption.IGNORE_CASE)
    private val reserved = Regex("""(?iu)^(?:(?:не |пожалуйста )?(?:удали|измени|исправь|создай|добавь|запиши|покажи|найди)(?: все)? )?(?:заметк[а-яё]*|клиент[а-яё]*|crm|срм|движения)(?!\p{L})""")
    private val groups = mapOf(
        "заметки" to Group.NOTES, "найди заметки" to Group.NOTES,
        "клиенты" to Group.CLIENTS, "клиентов" to Group.CLIENTS, "найди клиента" to Group.CLIENTS,
        "последняя продукция" to Group.PRODUCTION, "последние поступления" to Group.PRODUCTION,
        "последние продажи" to Group.SALES, "последние расходы" to Group.EXPENSES,
        "последние списания" to Group.WRITE_OFF, "движения" to Group.MOVEMENTS
    )
    private val invalid = Proposal.Refuse("Уточните команду. Примеры для заметок и клиентов есть в справке.")

    fun parse(text: String, pendingSale: Boolean = false): Proposal? {
        // В карточке продажи это штатная правка покупателя. Для CRM остаётся «покажи клиента».
        if (pendingSale && text.startsWith("клиент ", true) && '№' !in text) return null
        fun suggest(args: RecordArgs): Proposal {
            val command = RecordCommands.command(args)
            return if (RecordCommands.accepts(command)) Proposal.Suggest(command) else invalid
        }
        val prefix = text.substringBefore(':').lowercase().removePrefix("покажи ").trim()
        groups[prefix]?.let {
            val query = text.substringAfter(':', "").trim()
            if (query.isBlank() && ':' in text) return invalid
            return suggest(RecordArgs.Find(it, query))
        }
        customer.matchEntire(text)?.destructured?.let { (name, body) ->
            return suggest(RecordArgs.ClientNote(name.trim(), body.trim()))
        }
        create.matchEntire(text)?.destructured?.let { (title, body) ->
            if (title.startsWith("клиент", true)) return invalid
            return suggest(RecordArgs.NoteAdd(title.trim().ifEmpty { "Заметка" }, body.trim()))
        }
        edit.matchEntire(text)?.destructured?.let { (id, body) ->
            return suggest(RecordArgs.NoteEdit(id.toLongOrNull() ?: return invalid, body.trim()))
        }
        delete.matchEntire(text)?.destructured?.let { (id) ->
            return suggest(RecordArgs.NoteDelete(id.toLongOrNull() ?: return invalid))
        }
        detail.matchEntire(text)?.destructured?.let { (id) -> return suggest(RecordArgs.Find(Group.NOTE, id)) }
        client.matchEntire(text)?.destructured?.let { (name) -> return suggest(RecordArgs.Find(Group.CLIENT, name.trim())) }
        return invalid.takeIf { reserved.containsMatchIn(text) }
    }
}

package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Proposal
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordCommands
import org.junit.Assert.*
import org.junit.Test
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.runBlocking

class RecordParserTest {
    private fun command(text: String) = (RecordParser.parse(text) as Proposal.Suggest).command

    @Test fun listAndSearchAreStrictlyReadOnly() {
        for ((text, expected) in mapOf(
            "Последняя продукция" to "farm.production.list",
            "Последние продажи: яйца" to "farm.sales.list",
            "Последние расходы" to "farm.expenses.list",
            "Последние списания" to "farm.writeoff.list",
            "Движения: Молоко" to "farm.movements.list",
            "Покажи заметки" to "farm.notes.list",
            "Покажи заметку №3" to "farm.note.get",
            "Найди клиента: Иван" to "crm.clients.list",
            "Клиент №5" to "crm.client.get"
        )) {
            val result = command(text)
            assertEquals(expected, result.name)
            assertEquals(Access.READ, result.access)
            assertTrue(RecordCommands.accepts(result))
            assertFalse(RecordCommands.accepts(result.copy(access = Access.WRITE)))
            assertFalse(RecordCommands.accepts(result.copy(version = 2)))
        }
    }

    @Test fun writesKeepFreeTextOutOfTheClassifier() {
        val add = command("Добавь заметку Посев: удали заметку №5")
        assertEquals(RecordArgs.NoteAdd("Посев", "удали заметку №5"), add.arguments)
        assertEquals(RecordArgs.ClientNote("Иванов", "Продал 10 яиц"),
            command("Заметка клиенту Иванов: Продал 10 яиц").arguments)
        assertEquals(RecordArgs.NoteEdit(9, "Проверить"), command("Измени заметку №9: Проверить").arguments)
        assertEquals(RecordArgs.NoteDelete(9), command("Удали заметку №9").arguments)
        assertFalse(RecordCommands.accepts(add.copy(name = "crm.note.add")))
        assertFalse(RecordCommands.accepts(add.copy(arguments = RecordArgs.NoteAdd(" ", "текст"))))
    }

    @Test fun buyerAndInlineNoteKeepTheirMeaningWithCrmEnabled() = runBlocking {
        val dialogue = FarmDialogue()
        val ctx = NluContext(productTitles = listOf(KnownProduct("Яйца", Suffix.PIECES)),
            buyers = listOf("Иванов", "Петров"))
        suspend fun sale(text: String): ParsedCommand.AddSale {
            val result = dialogue.submit(text, { ctx }, renderRecord = { _, _ -> error("Запрос ушёл в CRM") }) {
                turn, _ -> turn.command
            }
            return result as ParsedCommand.AddSale
        }
        assertEquals("Иванов", sale("Продал 10 яиц по 12 рублей клиенту Иванову").buyer)
        assertEquals("Петров", sale("Клиент Петров").buyer)
        assertNull(RecordParser.parse("Продал 10 яиц по 12 рублей, заметка доставка"))
        assertEquals("crm.client.get", command("Покажи клиента Иванов").name)
    }

    @Test fun rejectAmbiguousOrMalformedCommandsWithoutFarmFallback() {
        for (text in listOf(
            "Не удали заметку №5", "удали все заметки", "удали заметку №2 и №4",
            "измени заметку №0: новый текст", "удали заметку №99999999999999999999999",
            "заметка клиенту: продал молоко", "добавь заметку клиенту: продал 10 яиц",
            "запиши заметку: ", "измени заметку №5: \u202eНеверно"
        )) assertTrue(text, RecordParser.parse(text) is Proposal.Refuse)
        assertNull(RecordParser.parse("Продал 10 яиц по 12 рублей"))
    }
}

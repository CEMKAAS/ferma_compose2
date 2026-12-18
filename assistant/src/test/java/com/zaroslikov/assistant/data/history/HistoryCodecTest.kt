package com.zaroslikov.assistant.data.history

import com.zaroslikov.assistant.core.Clarification
import com.zaroslikov.assistant.core.DialogueState
import com.zaroslikov.assistant.core.Origin
import com.zaroslikov.assistant.engine.toWrite
import com.zaroslikov.assistant.model.ActionCard
import com.zaroslikov.assistant.model.ActionStatus
import com.zaroslikov.assistant.model.AnalysisCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.model.ChatAuthor
import com.zaroslikov.assistant.model.ChatMessage
import com.zaroslikov.assistant.model.Journal
import com.zaroslikov.assistant.tools.AnalysisArgs
import com.zaroslikov.assistant.tools.AnalysisOptions
import com.zaroslikov.assistant.tools.AnimalArgs
import com.zaroslikov.assistant.tools.AnimalRef
import com.zaroslikov.assistant.tools.ExpenseArgs
import com.zaroslikov.assistant.tools.FarmCommands
import com.zaroslikov.assistant.tools.Field
import com.zaroslikov.assistant.tools.FieldIssue
import com.zaroslikov.assistant.tools.ProductRef
import com.zaroslikov.assistant.tools.ProductionArgs
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.tools.ReportKind
import com.zaroslikov.assistant.tools.ReportPeriod
import com.zaroslikov.assistant.tools.SaleArgs
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCodecTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val yesterday = today.minusDays(1)
    private val animal = AnimalRef(45, "Милка", "Корова", false)
    private val products = listOf(ProductRef("Молоко", Suffix.LITERS), ProductRef("Молоко", Suffix.KILOGRAM, true))
    private val production = ProductionArgs("Молоко", 4.25, Suffix.LITERS, yesterday, animal, "Утро", true)
    private val rows = listOf(CardRow("Объём", "4,25 л"))

    private fun roundTrip(state: DialogueState) {
        assertEquals(state, HistoryCodec.decodeContext(requireNotNull(HistoryCodec.encodeContext(state))))
    }

    private fun roundTrip(message: ChatMessage) = HistoryCodec.decodeMessage(HistoryCodec.encodeMessage(message))

    @Test fun rebootOrClockChangeCannotExtendConfirmation() {
        val wall = 1_800_000_000_000L
        val started = 600_000L
        val afterBoot = 660_000L
        val restored = requireNotNull(restoredStart(started, wall, afterBoot, wall + 86_400_000))
        assertTrue(afterBoot - restored >= 300_000)
        assertEquals(started, restoredStart(started, wall, afterBoot, wall + 1_000))
        assertNull(restoredStart(started, wall, 2_000, wall + 400_000))
        assertNull(restoredStart(started, wall, afterBoot, wall - 1))
    }

    @Test fun draftsKeepDatesChoicesPricesAndOrigins() {
        listOf(
            production,
            production.copy(animal = null, animalChoices = listOf(animal), productChoices = products),
            SaleArgs("Молоко", 5.0, null, null, 150.25, null, yesterday, "Доставка", true,
                ProductOrigin.EXPENSES, products, listOf("Оля", "Олег"), true, FieldIssue(Field.PRICE_BASIS, "basis")),
            ExpenseArgs("Зерно", null, Suffix.GRAM, 12.0, null, "Корм", yesterday, null, true, true, false),
            AnimalArgs("Милка", "Корова", AnimalSpecies.COW, false, 1, today, 100.0, 100.0, "Покупка")
        ).forEach {
            val command = FarmCommands.command(it).copy(origins = mapOf("date" to Origin.EXPLICIT, "title" to Origin.INHERITED))
            roundTrip(DialogueState(draft = command, interpretedOn = today))
        }
    }

    @Test fun analyticalQuestionCanCoexistWithDraft() {
        val report = AnalysisArgs(ReportKind.SALES, "Молоко", ReportPeriod(yesterday, today, "Два дня", false),
            AnimalSpecies.COW, true, products.last())
        listOf(report, AnalysisOptions(report, products), AnalysisOptions(null, products)).forEach {
            val question = Clarification("unit", "choice", "В каких единицах?", listOf("кг", "л"),
                FarmCommands.command(it).copy(origins = mapOf("unit" to Origin.EXACT_LOOKUP)))
            roundTrip(DialogueState(FarmCommands.command(production), question, interpretedOn = today))
        }
        roundTrip(DialogueState(question = Clarification("period", "period", "За какой срок?"), interpretedOn = today))
        roundTrip(DialogueState(cancelled = true))
    }

    @Test fun emptyOrRecordContextDoesNotPersist() {
        assertNull(HistoryCodec.encodeContext(DialogueState()))
        val deletion = RecordCommands.command(RecordArgs.NoteDelete(5))
        assertNull(HistoryCodec.encodeContext(DialogueState(deletion, interpretedOn = today)))
    }

    @Test fun damagedOrIncompatibleContextFailsClosed() {
        val command = FarmCommands.command(production)
        val data = requireNotNull(HistoryCodec.encodeContext(DialogueState(command, interpretedOn = today)))
        listOf(
            data.dropLast(1),
            data.replaceFirst("\"version\":1", "\"version\":2"),
            data.replace("\"version\":1", "\"version\":2"),
            data.replace(command.name, "farm.sale.add"),
            data.replace("LITERS", "UNKNOWN_UNIT"),
            data.replace("\"missing\":[]", "\"missing\":[\"count\"]"),
            data.replace("\"production\"", "\"delete\"")
        ).forEach {
            assertFalse(it == data)
            assertThrows(IllegalArgumentException::class.java) { HistoryCodec.decodeContext(it) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            HistoryCodec.encodeContext(DialogueState(command.copy(version = 3), interpretedOn = today))
        }
    }

    @Test fun historyKeepsAnalyticsErrorsSuggestionsAndReceiptSource() {
        val report = AnalysisCard("Отчёт", "Вчера", rows, "Клиенты", listOf(CardRow("Иван", "2 л")))
        val message = ChatMessage(Long.MIN_VALUE, ChatAuthor.ASSISTANT, "Молоко\n«Утро»", analysis = report,
            suggestions = listOf("Ещё", "За месяц"))
        assertEquals(message, roundTrip(message))
        val error = ChatMessage(1, ChatAuthor.ASSISTANT, "Ошибка", isError = true)
        assertEquals(error, roundTrip(error))
        val request = ChatMessage(2, ChatAuthor.USER, "Помощь")
        assertEquals(request, roundTrip(request))
        Journal.entries.forEach { journal ->
            val receipt = ChatMessage(3, ChatAuthor.ASSISTANT, "Готово", receiptId = "42", journal = journal)
            assertEquals(receipt, roundTrip(receipt))
            val shown = receipt.copy(receiptId = null)
            assertEquals(shown, roundTrip(shown))
            assertEquals("42", roundTrip(shown).operationId)
        }
    }

    @Test fun archiveHasNoExecutableCardOrUndo() {
        ActionStatus.entries.forEach { status ->
            val card = ActionCard(FarmCommands.command(production).toWrite(), "Молоко", rows, status, canUndo = true)
            val payload = HistoryCodec.encodeMessage(ChatMessage(9, ChatAuthor.ASSISTANT, "Проверьте", action = card))
            assertFalse(payload.contains("Милка"))
            assertFalse(payload.contains("canUndo"))
            val result = HistoryCodec.decodeMessage(payload)
            assertNull(result.action)
            val archive = requireNotNull(result.analysis)
            assertEquals(rows, archive.rows)
            assertEquals(card.title, archive.title)
            val subtitle = requireNotNull(archive.subtitle)
            when (status) {
                ActionStatus.SAVING, ActionStatus.UNDOING, ActionStatus.UNKNOWN -> assertTrue(subtitle.contains("неизвестен"))
                ActionStatus.PENDING -> assertTrue(subtitle.contains("без подтверждения"))
                else -> assertTrue(subtitle.isNotBlank())
            }
        }
    }
}

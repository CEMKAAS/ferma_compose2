package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.nlu.AnalysisKind
import com.zaroslikov.assistant.nlu.KnownAnimal
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Period
import com.zaroslikov.assistant.nlu.SlotIssue
import com.zaroslikov.assistant.tools.FarmCommands
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FarmMappingTest {
    private val date = LocalDate.of(2026, 12, 17)
    private val animal = KnownAnimal(72, "Марта", "Корова", false)
    private val milk = KnownProduct("Молоко", Suffix.LITERS)
    private val options = listOf(milk, milk.copy(origin = ProductOrigin.EXPENSES, isExpense = true))
    private val sale = ParsedCommand.AddSale("Молоко", 2.5, Suffix.LITERS, 27.0, null,
        "Иван", date, "Доставка", true, ProductOrigin.ADD)

    @Test fun draftsKeepOptionalValuesCandidatesAndIssues() {
        val drafts = listOf(
            ParsedCommand.AddProduction("Молоко", 4.0, Suffix.LITERS, date, animal, "Утро", true),
            ParsedCommand.AddProduction(null, null, null, date, animalChoices = emptyList()),
            ParsedCommand.AddProduction("Молоко", 1.0, null, date, animalChoices = listOf(animal), productChoices = options),
            sale, sale.copy(pricePerUnit = null, priceTotal = 67.5),
            sale.copy(productChoices = options, buyerChoices = listOf("Иван", "Иван П."), needsPriceBasis = true),
            ParsedCommand.AddExpense("Корм", null, null, null, 300.0, "Питание", date, "Тест", true, true, true),
            ParsedCommand.AddAnimal(null, "Коровы", AnimalSpecies.COW, false, 2, date, 60000.0, 30000.0, "Покупка")
        ) + MissingSlot.entries.map { sale.copy(issue = SlotIssue(it, "error")) }
        for (draft in drafts) {
            val command = draft.toCommand()
            assertEquals(Access.WRITE, command.access)
            assertEquals(draft, command.toWrite())
            draft.missingSlot()?.let { assertTrue(it.name.lowercase() in command.missing) }
        }
    }

    @Test fun readAndFollowUpPreserveSelectedProductAndAlternatives() {
        for (kind in AnalysisKind.entries) {
            val query = ParsedCommand.Analysis(kind, "Молоко", Period.allTime(date), AnimalSpecies.COW, false, milk)
            assertEquals(Access.READ, query.toCommand().access)
            assertEquals(query, query.toCommand().toAnalysis())
            val question = ParsedCommand.Clarify("product_id", "ambiguous_origin", "Какой товар?", listOf("свой", "покупной"), options, query)
            for (q in listOf(question, question.copy(analysis = null), question.copy(products = emptyList()),
                question.copy(analysis = null, products = emptyList()))) {
                assertEquals(q, q.toClarification().toParsed())
            }
        }
    }

    @Test fun malformedMetadataCannotBeDecoded() {
        val command = sale.toCommand()
        val invalid = listOf(command.copy(version = 2), command.copy(access = Access.READ),
            command.copy(name = "farm.expense.add"), command.copy(missing = setOf("price")))
        invalid.forEach {
            assertFalse(FarmCommands.accepts(it))
            assertThrows(IllegalArgumentException::class.java) { it.toWrite() }
        }
    }
}

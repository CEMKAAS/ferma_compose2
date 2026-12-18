package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Clarification
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.nlu.AnalysisKind
import com.zaroslikov.assistant.nlu.KnownAnimal
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.MissingSlot
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Period
import com.zaroslikov.assistant.nlu.SlotIssue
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
import com.zaroslikov.assistant.tools.ReportKind
import com.zaroslikov.assistant.tools.ReportPeriod
import com.zaroslikov.assistant.tools.SaleArgs

private fun KnownProduct.ref() = ProductRef(title, suffix, isExpense, origin)
private fun ProductRef.known() = KnownProduct(title, suffix, isExpense, origin)
private fun KnownAnimal.ref() = AnimalRef(id, name, type, isGroup)
private fun AnimalRef.known() = KnownAnimal(id, name, type, isGroup)
private fun SlotIssue.ref() = FieldIssue(Field.valueOf(slot.name), code)
private fun FieldIssue.known() = SlotIssue(MissingSlot.valueOf(field.name), code)

fun ParsedCommand.Write.toCommand(): Command = FarmCommands.command(
    when (this) {
        is ParsedCommand.AddProduction -> ProductionArgs(
            title, count, suffix, date, animal?.ref(), note, titleResolved,
            animalChoices?.map { it.ref() }, productChoices.map { it.ref() }, issue?.ref()
        )
        is ParsedCommand.AddSale -> SaleArgs(
            title, count, suffix, pricePerUnit, priceTotal, buyer, date, note, titleResolved,
            productOrigin, productChoices.map { it.ref() }, buyerChoices, needsPriceBasis, issue?.ref()
        )
        is ParsedCommand.AddExpense -> ExpenseArgs(
            title, count, suffix, pricePerUnit, priceTotal, category, date, note, titleResolved,
            needsUnpackedQuantity, needsPriceBasis, issue?.ref()
        )
        is ParsedCommand.AddAnimal -> AnimalArgs(
            name, type, species, sex, count, date, priceTotal, purchaseRate, note, issue?.ref()
        )
    }
)

fun Command.toWrite(): ParsedCommand.Write {
    require(FarmCommands.accepts(this))
    return when (val args = arguments) {
        is ProductionArgs -> with(args) {
            ParsedCommand.AddProduction(title, count, suffix, date, animal?.known(), note, titleResolved,
                animalChoices?.map { it.known() }, productChoices.map { it.known() }, issue?.known())
        }
        is SaleArgs -> with(args) {
            ParsedCommand.AddSale(title, count, suffix, pricePerUnit, priceTotal, buyer, date, note, titleResolved,
                productOrigin, productChoices.map { it.known() }, buyerChoices, needsPriceBasis, issue?.known())
        }
        is ExpenseArgs -> with(args) {
            ParsedCommand.AddExpense(title, count, suffix, pricePerUnit, priceTotal, category, date, note,
                titleResolved, needsUnpackedQuantity, needsPriceBasis, issue?.known())
        }
        is AnimalArgs -> with(args) {
            ParsedCommand.AddAnimal(name, type, species, sex, count, date, priceTotal, purchaseRate, note, issue?.known())
        }
        else -> throw IllegalArgumentException("Ожидалась команда записи")
    }
}

private fun ParsedCommand.Analysis.args() = AnalysisArgs(
    ReportKind.valueOf(kind.name), product, ReportPeriod(period.begin, period.end, period.label, period.isAllTime),
    species, periodExplicit, selectedProduct?.ref()
)

private fun AnalysisArgs.parsed() = ParsedCommand.Analysis(
    AnalysisKind.valueOf(kind.name), product, Period(period.begin, period.end, period.label, period.isAllTime),
    species, periodExplicit, selectedProduct?.known()
)

fun ParsedCommand.Analysis.toCommand(): Command = FarmCommands.command(args())

fun Command.toAnalysis(): ParsedCommand.Analysis {
    val args = arguments
    require(FarmCommands.accepts(this) && args is AnalysisArgs)
    return args.parsed()
}

fun ParsedCommand.Clarify.toClarification(): Clarification {
    val subject = if (products.isEmpty()) analysis?.toCommand()
    else FarmCommands.command(AnalysisOptions(analysis?.args(), products.map { it.ref() }))
    return Clarification(field, code, question, candidates, subject)
}

fun Clarification.toParsed(): ParsedCommand.Clarify {
    val command = subject
    require(command == null || FarmCommands.accepts(command))
    val options = when (val args = command?.arguments) {
        is AnalysisOptions -> args
        is AnalysisArgs -> AnalysisOptions(args, emptyList())
        null -> AnalysisOptions(null, emptyList())
        else -> throw IllegalArgumentException("Недопустимый предмет уточнения")
    }
    return ParsedCommand.Clarify(field, code, question, candidates, options.products.map { it.known() },
        options.analysis?.parsed())
}

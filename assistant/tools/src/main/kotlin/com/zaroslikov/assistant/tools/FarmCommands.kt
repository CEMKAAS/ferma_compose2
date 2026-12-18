package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Command
import com.zaroslikov.domain.models.enums.Suffix

/** Формат v1. Совместимость предложения не даёт разрешения на запись. */
object FarmCommands {
    fun accepts(command: Command): Boolean {
        val args = command.arguments as? FarmArguments ?: return false
        return command.copy(origins = emptyMap()) == FarmCommands.command(args)
    }

    fun command(args: FarmArguments): Command {
        val fields = Fields()
        if (args is WriteArgs) {
            fields.requireField("date")
            args.issue?.let { fields.requireField(it.field.name.lowercase(), missing = true) }
        }
        val name = with(fields) {
            when (args) {
                is ProductionArgs -> {
                    product(args.title, args.count, args.suffix)
                    if (args.productChoices.isNotEmpty()) choice("unit", args.productChoices.size)
                    args.animalChoices?.let { choice("animal", it.size) }
                    "farm.production.add"
                }
                is SaleArgs -> {
                    product(args.title, args.count, args.suffix)
                    price(args.pricePerUnit, args.priceTotal, args.count, args.needsPriceBasis)
                    if (args.productChoices.isNotEmpty()) {
                        val origins = args.productChoices.map { it.origin }.distinct()
                        val units = args.productChoices.map { it.suffix }.distinct()
                        if (origins.size > 1) choice("origin", origins.size)
                        if (origins.size == 1 || units.size > 1) choice("unit", units.size)
                    }
                    if (args.buyerChoices.isNotEmpty()) choice("buyer", args.buyerChoices.size)
                    "farm.sale.add"
                }
                is ExpenseArgs -> {
                    val needsCount = args.count != null || args.pricePerUnit != null || args.needsUnpackedQuantity
                    product(args.title, args.count, args.suffix, needsCount)
                    if (args.needsUnpackedQuantity) requireField("count", missing = true)
                    price(args.pricePerUnit, args.priceTotal, args.count ?: 1.0, args.needsPriceBasis)
                    "farm.expense.add"
                }
                is AnimalArgs -> {
                    requireField("animal_type", args.type.isNullOrBlank())
                    requireField("head_count", args.count <= 0)
                    if (args.count <= 1) requireField("animal_name", args.name.isNullOrBlank())
                    args.priceTotal?.let { requireField("price", !it.isFinite() || it <= 0) }
                    "farm.animal.add"
                }
                is AnalysisArgs -> {
                    requireField("kind")
                    requireField("period")
                    "farm.analysis"
                }
                is AnalysisOptions -> {
                    if (args.products.map { it.origin }.distinct().size > 1) choice("origin", args.products.size)
                    if (args.products.map { it.suffix }.distinct().size > 1) choice("unit", args.products.size)
                    "farm.analysis.clarify"
                }
            }
        }
        return Command(name, 1, if (args is WriteArgs) Access.WRITE else Access.READ, args,
            required = fields.required, missing = fields.missing, ambiguous = fields.ambiguous)
    }

    /** Перечисляем все пробелы. Порядок вопросов и окончательная проверка остаются в приложении. */
    private class Fields {
        val required = mutableSetOf<String>()
        val missing = mutableSetOf<String>()
        val ambiguous = mutableSetOf<String>()

        fun requireField(field: String, missing: Boolean = false) {
            required += field
            if (missing) this.missing += field
        }

        fun choice(field: String, size: Int) {
            requireField(field, missing = true)
            if (size > 1) ambiguous += field
        }

        fun product(title: String?, count: Double?, unit: Suffix?, needsCount: Boolean = true) {
            requireField("title", title.isNullOrBlank())
            if (needsCount) {
                val integral = unit == Suffix.PIECES || unit == Suffix.UNITS || unit == Suffix.HEADS
                requireField("count", count == null || !count.isFinite() || count <= 0 || integral && count % 1.0 != 0.0)
                requireField("unit", unit == null)
            }
        }

        fun price(rate: Double?, total: Double?, count: Double?, uncertain: Boolean) {
            val amount = rate ?: total
            val derived = when {
                amount == null || count == null -> null
                rate != null -> rate * count
                else -> amount / count
            }
            requireField("price", amount == null || !amount.isFinite() || amount <= 0 ||
                rate != null && total != null || derived != null && (!derived.isFinite() || derived <= 0))
            if (uncertain) choice("price_basis", 2)
        }
    }
}

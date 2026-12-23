package com.zaroslikov.assistant.nlu

import com.zaroslikov.assistant.nlu.SlotOrigin.*

enum class SlotOrigin { EXPLICIT, EXACT_LOOKUP, FUZZY_LOOKUP, LEXICON, IMPLIED, DEFAULT, INHERITED }
enum class DiagnosticFlag { UNRESOLVED_DATE, UNRESOLVED_NUMBER, UNRESOLVED_CURRENCY, CONFLICT, NEGATION, UNHANDLED }

enum class IntentDecision { RULE, NO_POSITIVE_SCORE, FIRST_ON_TIE, HELP_WITH_DATA, HIGHEST_SCORE }

data class IntentRanking(val selected: IntentType, val candidates: List<Pair<IntentType, Int>>) {
    val margin = candidates.getOrNull(1)?.let { candidates.first().second - it.second }
    val tied = margin == 0
    val reason = when {
        candidates.isEmpty() -> IntentDecision.RULE
        selected == IntentType.UNKNOWN -> IntentDecision.NO_POSITIVE_SCORE
        selected != candidates.first().first -> IntentDecision.HELP_WITH_DATA
        tied -> IntentDecision.FIRST_ON_TIE
        else -> IntentDecision.HIGHEST_SCORE
    }
}

/** Баллы сравнимы только в рамках одного поиска, это не вероятности. */
data class EntityRanking(val candidates: List<Pair<String, Double>>, val threshold: Double) {
    val margin = candidates.getOrNull(1)?.let { candidates.first().second - it.second }
    val tied = margin == 0.0
    val passesThreshold = candidates.first().second >= threshold
}

/** Локальная диагностика. Содержит данные проекта, не предназначена для журнала и аналитики. */
data class DetailedTurn(
    val turn: Turn,
    val origins: Map<String, SlotOrigin>,
    val flags: Set<DiagnosticFlag>,
    val intent: IntentRanking?,
    val entities: List<EntityRanking>,
    val spans: List<IntRange>,
    val correction: Boolean
)

/** Наблюдаем один синхронный разбор, включая вложенные обращения к общим словарям. */
internal class ParseTrace {
    var tokens: List<Token>? = null
    val spans = mutableListOf<IntRange>()
    val flags = mutableSetOf<DiagnosticFlag>()
    var correction = false
    var intent: IntentType? = null
    var scores = emptyList<Pair<IntentType, Int>>()
    val entities = mutableListOf<EntityRanking>()
    var titleSource: SlotOrigin? = null
    var implicitQuantity = false

    fun rank(values: List<Pair<String, Double>>, threshold: Double) {
        if (values.isNotEmpty()) entities += EntityRanking(values.sortedByDescending { it.second }.take(3), threshold)
    }

    companion object {
        private val local = ThreadLocal<ParseTrace>()
        val current: ParseTrace? get() = local.get()

        fun observe(ctx: NluContext, state: Dialogue, block: () -> Turn): DetailedTurn {
            val trace = ParseTrace()
            val previous = current
            local.set(trace)
            val turn = try {
                block()
            } finally {
                if (previous == null) local.remove() else local.set(previous)
            }
            return trace.result(turn, ctx, state)
        }
    }

    private fun result(turn: Turn, ctx: NluContext, state: Dialogue): DetailedTurn {
        val fields = tokens.orEmpty().takeWhile { t -> StopWords.NOTE_MARKERS.none(t.text::startsWith) }
        val command = turn.command
        val reason = turn.reason.orEmpty()
        if (fields.any { it.text in setOf("нет", "не", "никогда", "нельзя") }) flags += DiagnosticFlag.NEGATION
        if (command is ParsedCommand.Unknown || command is ParsedCommand.Unsupported) {
            flags += DiagnosticFlag.UNHANDLED
            if (fields.any { it.isNumber }) flags += DiagnosticFlag.UNRESOLVED_NUMBER
            if (fields.any { it.isDate }) flags += DiagnosticFlag.UNRESOLVED_DATE
            if (fields.any { Units.isCurrencyWord(it.text) }) flags += DiagnosticFlag.UNRESOLVED_CURRENCY
        }
        if ("conflict" in reason || "incompatible" in reason || "multiple" in reason) flags += DiagnosticFlag.CONFLICT
        val ranking = intent?.let { IntentRanking(it, scores.sortedByDescending { pair -> pair.second }) }
        val origins = sources(command, fields, ctx, state)
        return DetailedTurn(turn, origins, flags, ranking, entities, spans, correction)
    }
}

fun AssistantNlu.detailedTurn(text: String, ctx: NluContext, state: Dialogue = Dialogue()): DetailedTurn =
    ParseTrace.observe(ctx, state) { turn(text, ctx, state) }

/** Наблюдение не участвует в выборе команды. Сравниваем значения уже после проверки и пересчёта единиц. */
private fun ParseTrace.sources(
    result: ParsedCommand, fields: List<Token>, ctx: NluContext, state: Dialogue
): Map<String, SlotOrigin> = buildMap {
    val command = if (result is ParsedCommand.Clarify) result.analysis ?: return@buildMap else result
    val words = fields.map { it.text }
    val old = state.write
    fun source(key: String, value: Any?, previous: Any?, origin: SlotOrigin = EXPLICIT) {
        if (value != null) put(key, if (value == previous) INHERITED else origin)
    }
    fun lookup(value: String?) = if (value != null && normalizeRu(value) in words.joinToString(" "))
        EXACT_LOOKUP else FUZZY_LOOKUP
    fun product(title: String?, previous: String?, count: Double?, oldCount: Double?,
                unit: com.zaroslikov.domain.models.enums.Suffix?, oldUnit: com.zaroslikov.domain.models.enums.Suffix?) {
        source("title", title, previous, titleSource ?: EXPLICIT)
        source("count", count, oldCount, when {
            implicitQuantity -> IMPLIED
            fields.none { it.isNumber || it.text.startsWith("пол") } -> DEFAULT
            else -> EXPLICIT
        })
        source("unit", unit, oldUnit, when {
            words.any(Units::isUnitWord) -> EXPLICIT
            title != null && ctx.productTitles.any { it.title == title && it.suffix == unit } -> EXACT_LOOKUP
            titleSource == LEXICON -> LEXICON
            else -> DEFAULT
        })
    }
    fun money(rate: Double?, total: Double?, oldRate: Double?, oldTotal: Double?, needsBasis: Boolean) {
        source("price", rate ?: total, oldRate ?: oldTotal)
        if (!needsBasis && (rate != null || total != null)) {
            val explicit = words.any { it in setOf("за", "по", "всего", "итого", "сумма") }
            put("price_basis", when {
                explicit -> EXPLICIT
                rate != null && oldRate != null || total != null && oldTotal != null -> INHERITED
                else -> IMPLIED
            })
        }
    }
    if (command is ParsedCommand.Write) {
        val date = RuDates.extractDate(fields, ctx.today)
        source("date", command.date, old?.date, if (date == null) DEFAULT else EXPLICIT)
        source("note", command.note, old?.note)
    }
    when (command) {
        is ParsedCommand.AddProduction -> {
            val before = old as? ParsedCommand.AddProduction
            product(command.title, before?.title, command.count, before?.count, command.suffix, before?.suffix)
            source("animal", command.animal, before?.animal, lookup(command.animal?.name))
        }
        is ParsedCommand.AddSale -> {
            val before = old as? ParsedCommand.AddSale
            product(command.title, before?.title, command.count, before?.count, command.suffix, before?.suffix)
            money(command.pricePerUnit, command.priceTotal, before?.pricePerUnit, before?.priceTotal, command.needsPriceBasis)
            source("buyer", command.buyer, before?.buyer, lookup(command.buyer))
            source("origin", command.productOrigin, before?.productOrigin,
                if (fields.originHint() != null) EXPLICIT else EXACT_LOOKUP)
        }
        is ParsedCommand.AddExpense -> {
            val before = old as? ParsedCommand.AddExpense
            product(command.title, before?.title, command.count, before?.count, command.suffix, before?.suffix)
            money(command.pricePerUnit, command.priceTotal, before?.pricePerUnit, before?.priceTotal, command.needsPriceBasis)
            source("category", command.category, before?.category, when {
                command.category in ctx.expenseCategories -> lookup(command.category)
                words.any { it.startsWith("категори") } -> EXPLICIT
                else -> LEXICON
            })
        }
        is ParsedCommand.AddAnimal -> {
            val before = old as? ParsedCommand.AddAnimal
            source("animal_name", command.name, before?.name)
            source("animal_type", command.type, before?.type, if (words.any(Lexicon::isSpeciesWord)) LEXICON else EXPLICIT)
            source("species", command.species, before?.species, if (words.any(Lexicon::isSpeciesWord)) LEXICON else DEFAULT)
            source("sex", command.sex, before?.sex, if (words.any { it.startsWith("сам") }) EXPLICIT else LEXICON)
            source("head_count", command.count, before?.count, if (fields.any { it.number == command.count.toDouble() }) EXPLICIT else DEFAULT)
            source("purchase_rate", command.purchaseRate, before?.purchaseRate)
            source("price", command.priceTotal, before?.priceTotal, if (command.purchaseRate == null) EXPLICIT else IMPLIED)
        }
        is ParsedCommand.Analysis -> {
            val before = state.question?.analysis
            source("kind", command.kind, before?.kind, LEXICON)
            source("period", command.period, before?.period, if (command.periodExplicit) EXPLICIT else DEFAULT)
            source("species", command.species, before?.species, LEXICON)
            source("product", command.product, before?.product, titleSource ?: EXPLICIT)
            source("unit", command.selectedProduct?.suffix, before?.selectedProduct?.suffix,
                if (words.any(Units::isUnitWord)) EXPLICIT else EXACT_LOOKUP)
            source("origin", command.selectedProduct?.origin, before?.selectedProduct?.origin,
                if (fields.originHint() != null) EXPLICIT else EXACT_LOOKUP)
        }
        else -> Unit
    }
}

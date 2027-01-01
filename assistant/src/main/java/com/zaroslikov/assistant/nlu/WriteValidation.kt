package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix

private val badNumber = Regex("""\d[.,]{2,}\d|\d+,\d+[.,]\d+|\d+\.\d+,\d+|\d[eе][+-]?\d""")
private val invalidIso = Regex("""\d{4}-\d{1,2}-\d{1,2}""")
private val noteMarker = Regex("""\b(?:примечани|пометк|заметк|коммент)""")

/** Проверяем и новую команду, и результат исправления. Текст примечания не участвует в проверке. */
internal fun validateWrite(
    command: ParsedCommand.Write,
    text: String,
    tokens: List<Token>,
    ctx: NluContext,
    previous: ParsedCommand.Write? = null
): ParsedCommand {
    val fields = tokens.takeWhile { token -> StopWords.NOTE_MARKERS.none(token.text::startsWith) }
    val raw = noteMarker.split(normalizeRu(text), limit = 2).first()
    val words = fields.map { it.text }
    val measuredBatch = command is ParsedCommand.AddSale && fields.measuredSaleBatch(ctx)
    if (!measuredBatch && words.any { it.startsWith("короб") }) {
        if ("поштучно" in words && command is ParsedCommand.AddSale) {
            val choices = ctx.productTitles.filter { it.title == command.title }
            if (choices.size > 1) return command.copy(productChoices = choices,
                issue = SlotIssue(MissingSlot.UNIT, "conflicting_units"), suffix = null)
        }
        return ParsedCommand.Unsupported("Не знаю размер упаковки. Укажите количество в единицах товара.")
    }
    if (!measuredBatch && words.any { it in setOf("мешок", "мешка", "мешков") } &&
        (command !is ParsedCommand.AddExpense || "по" in words))
        return ParsedCommand.Unsupported("Укажите количество без упаковки и сумму за всё.")

    val date = RuDates.extractDate(fields, ctx.today)
    val dateError = invalidIso.containsMatchIn(raw) || date?.value?.isAfter(ctx.today) == true ||
        command is ParsedCommand.AddSale && fields.saleSpansPeriod() ||
        fields.indices.any { i ->
            val w = words[i]
            w == "завтра" || w == "послезавтра" ||
                (fields[i].isDate || (fields.getOrNull(i - 1)?.isNumber == true && RuDates.monthOf(w) != null) ||
                    w in setOf("назад", "сегодня", "вчера", "позавчера")) && (date == null || i !in date.used)
        }
    val wrongCurrency = words.mapNotNull(Units::currency).any { it != ctx.currency }
    val malformed = badNumber.containsMatchIn(raw)
    val nonfinite = fields.any { it.number?.isFinite() == false || it.text in setOf("nan", "infinity") } || '∞' in raw
    val negative = fields.indexOfFirst { it.number != null && it.number <= 0.0 }
    val priceError = when {
        command is ParsedCommand.AddProduction -> false
        negative >= 0 -> words.getOrNull(negative - 1) in setOf("по", "за", "цена") ||
            words.getOrNull(negative - 1) == "на" && words.getOrNull(negative - 2) in setOf("цену", "сумму") ||
            words.getOrNull(negative + 1)?.let(Units::isCurrencyWord) == true
        else -> Regex("""(?:по|за|цена|сумма)\s*[-−–]?\s*(?:nan|infinity|∞|\d+[.,]{2,})""").containsMatchIn(raw)
    }
    val slot = when {
        priceError -> MissingSlot.PRICE
        command is ParsedCommand.AddAnimal -> MissingSlot.HEAD_COUNT
        else -> MissingSlot.COUNT
    }
    ParseTrace.current?.apply {
        if (dateError) flags += DiagnosticFlag.UNRESOLVED_DATE
        if (wrongCurrency) flags += DiagnosticFlag.UNRESOLVED_CURRENCY
        if (malformed || nonfinite || negative >= 0) flags += DiagnosticFlag.UNRESOLVED_NUMBER
    }
    val issue = when {
        dateError -> SlotIssue(MissingSlot.DATE, if ("период" in words && "по" in words) "reversed_period" else "invalid_calendar_date")
        wrongCurrency -> SlotIssue(MissingSlot.CURRENCY, "currency_differs_from_project")
        malformed -> SlotIssue(slot, "malformed_decimal")
        nonfinite -> SlotIssue(slot, "nonfinite_decimal")
        negative >= 0 || "минус" in words -> SlotIssue(slot, if (priceError) "negative_price" else "nonpositive_quantity")
        command is ParsedCommand.AddAnimal && command.count <= 0 ->
            SlotIssue(MissingSlot.HEAD_COUNT, if (fields.any { it.number?.rem(1.0)?.let { n -> n != 0.0 } == true })
                "fractional_animal_count" else "out_of_range_count")
        else -> null
    }
    val old = previous?.issue
    if (old != null && issue != null && old.slot != issue.slot) {
        return ParsedCommand.Unsupported("Исправьте сначала указанное поле или повторите команду целиком.")
    }
    val draft = when {
        issue != null -> command.invalidate(issue)
        old != null && command.issue == old -> {
            val fixed = when (old.slot) {
                MissingSlot.BUYER -> command is ParsedCommand.AddSale && command.buyer != null && command.buyer != (previous as? ParsedCommand.AddSale)?.buyer
                MissingSlot.DATE -> date != null
                MissingSlot.CURRENCY -> ctx.currency in words.mapNotNull(Units::currency) && fields.any { it.isNumber }
                MissingSlot.UNIT -> fields.quantityUnit() != null
                MissingSlot.PRICE_BASIS -> words.any { it in setOf("по", "за", "все", "всего", "итого", "единицу") }
                MissingSlot.COUNT -> when (command) {
                    is ParsedCommand.AddExpense -> command.count != null
                    is ParsedCommand.AddSale -> command.count != null
                    is ParsedCommand.AddProduction -> command.count != null
                    else -> false
                }
                MissingSlot.PRICE -> when (command) {
                    is ParsedCommand.AddAnimal -> command.priceTotal != null
                    is ParsedCommand.AddExpense -> command.priceTotal != null || command.pricePerUnit != null
                    is ParsedCommand.AddSale -> command.priceTotal != null || command.pricePerUnit != null
                    else -> false
                }
                else -> fields.any { it.isNumber }
            }
            if (fixed) command.withIssue(null) else command
        }
        else -> command
    }
    val resolved = resolveProduct(draft, fields, ctx, previous)
    // В исправлении количество может прийти из черновика, а единица — из справочника.
    if (resolved is ParsedCommand.AddSale && resolved.count != null &&
        fields.conflictingSaleGroup(resolved.count, resolved.suffix, resolved.title)) {
        return ParsedCommand.Unsupported("Товар, количество или единица не согласуются с указанной группой. Повторите продажу целиком.")
    }
    return resolved
}

internal fun ParsedCommand.Write.withIssue(issue: SlotIssue?) = when (this) {
    is ParsedCommand.AddProduction -> copy(issue = issue)
    is ParsedCommand.AddSale -> copy(issue = issue)
    is ParsedCommand.AddExpense -> copy(issue = issue)
    is ParsedCommand.AddAnimal -> copy(issue = issue)
}

/** Ошибочный параметр нельзя оставить как значение по умолчанию для следующей реплики. */
private fun ParsedCommand.Write.invalidate(error: SlotIssue): ParsedCommand.Write {
    val price = error.slot == MissingSlot.PRICE || error.slot == MissingSlot.CURRENCY
    val quantity = error.slot == MissingSlot.COUNT || error.slot == MissingSlot.HEAD_COUNT
    return when (this) {
        is ParsedCommand.AddProduction -> copy(count = count.takeUnless { quantity }, issue = error)
        is ParsedCommand.AddSale -> copy(count = count.takeUnless { quantity },
            priceTotal = priceTotal.takeUnless { price }, pricePerUnit = pricePerUnit.takeUnless { price },
            needsPriceBasis = !price && needsPriceBasis,
            issue = error.takeUnless { price && error.code == "nonfinite_decimal" })
        is ParsedCommand.AddExpense -> copy(count = count.takeUnless { quantity },
            priceTotal = priceTotal.takeUnless { price }, pricePerUnit = pricePerUnit.takeUnless { price },
            needsPriceBasis = !price && needsPriceBasis, issue = error)
        is ParsedCommand.AddAnimal -> copy(count = if (quantity) 0 else count,
            priceTotal = priceTotal.takeUnless { price }, purchaseRate = purchaseRate.takeUnless { price }, issue = error)
    }
}

internal fun List<Token>.originHint(): ProductOrigin? = when {
    any { it.text.startsWith("покупн") || it.text.startsWith("куплен") } -> ProductOrigin.EXPENSES
    any { it.text.startsWith("сво") || it.text.startsWith("собствен") } -> ProductOrigin.ADD
    else -> null
}

internal fun List<Token>.declaredUnitIndex(): Int? {
    val marker = indexOfFirst { it.text == "единица" }
    if (marker < 0 || getOrNull(marker - 1)?.isNumber == true) return null
    val index = if (getOrNull(marker + 1)?.text == "измерения") marker + 2 else marker + 1
    return index.takeIf { getOrNull(it)?.text?.let(Units::isUnitWord) == true }
}

internal fun List<Token>.quantityUnit(sale: Boolean = false): Suffix? {
    if (any { it.text in setOf("поштучно", "штуках") }) return Suffix.PIECES
    val declared = declaredUnitIndex()
    forEachIndexed { index, token ->
        if (declared != null && token.text == "единица") return@forEachIndexed
        if (sale && (wholeSaleUnitAt(index) || saleRateAt(index) != null)) return@forEachIndexed
        if (index == 0 || this[index - 1].isNumber || this[index - 1].text != "за" &&
            index != declared && token.text in setOf("литр", "килограмм", "штуку", "десяток", "дюжину")) {
            Units.unit(token.text, true)?.let { return it.suffix }
        }
    }
    return declared?.let { Units.unit(this[it].text, true)?.suffix }
}

/** Сначала выбираем запись справочника, затем приводим величину к её единице. */
private fun resolveProduct(
    command: ParsedCommand.Write,
    tokens: List<Token>,
    ctx: NluContext,
    previous: ParsedCommand.Write? = null
): ParsedCommand {
    val title = when (command) {
        is ParsedCommand.AddProduction -> command.title
        is ParsedCommand.AddSale -> command.title
        is ParsedCommand.AddExpense -> command.title
        is ParsedCommand.AddAnimal -> return command
    } ?: return command
    val known = ctx.productTitles.filter { normalizeRu(it.title) == normalizeRu(title) }
    val prior = previous?.takeIf {
        when (it) {
            is ParsedCommand.AddSale -> it.title == title
            is ParsedCommand.AddProduction -> it.title == title
            is ParsedCommand.AddExpense -> it.title == title
            else -> false
        }
    }
    val priorUnit = when (prior) {
        is ParsedCommand.AddSale -> prior.suffix
        is ParsedCommand.AddProduction -> prior.suffix
        is ParsedCommand.AddExpense -> prior.suffix
        else -> null
    }
    val unit = tokens.quantityUnit(sale = command is ParsedCommand.AddSale) ?: priorUnit
    // Ответ на вопрос о количестве может уточнить масштаб (мл вместо л), но не размерность.
    if (prior != null && priorUnit != null && unit != null &&
        (prior.missingSlot() == MissingSlot.COUNT || prior.issue?.code == "quantity_unit_changed") &&
        Units.convert(1.0, unit, priorUnit) == null) {
        return prior.withIssue(SlotIssue(MissingSlot.UNIT, "quantity_unit_changed"))
    }
    val origin = when (command) {
        is ParsedCommand.AddSale -> tokens.originHint() ?: (prior as? ParsedCommand.AddSale)?.productOrigin
        is ParsedCommand.AddProduction -> ProductOrigin.ADD
        else -> ProductOrigin.EXPENSES
    }
    // Продажа без списания с той же единицей запрещена при наличии складского товара.
    val inventoryUnits = known.filter { it.origin != ProductOrigin.SALE }.map { it.suffix }.toSet()
    val scope = known.filter {
        (origin == null || it.origin == origin) &&
            (it.origin != ProductOrigin.SALE || it.suffix !in inventoryUnits)
    }
    if (command is ParsedCommand.AddSale && known.isNotEmpty() && scope.isEmpty())
        return ParsedCommand.Unsupported("Такого товара с указанным происхождением нет в проекте. Уточните товар.")
    val options = if (unit == null) scope else scope
        .filter { Units.convert(1.0, unit, it.suffix) != null }
        .groupBy { it.origin }.values.flatMap { variants ->
            variants.filter { it.suffix == unit }.ifEmpty { variants }
        }
    val previousRateUnit = when (prior) {
        is ParsedCommand.AddSale -> prior.suffix.takeIf { prior.pricePerUnit != null && command is ParsedCommand.AddSale && command.pricePerUnit != null }
        is ParsedCommand.AddExpense -> prior.suffix.takeIf { prior.pricePerUnit != null && command is ParsedCommand.AddExpense && command.pricePerUnit != null }
        else -> null
    }
    val catalogUnit = options.map { it.suffix }.distinct().singleOrNull() ?: scope.map { it.suffix }.distinct().singleOrNull()
    val incompatible = command.withIssue(SlotIssue(MissingSlot.UNIT, "incompatible_unit"))
    val priceUnit = if (command is ParsedCommand.AddSale) {
        val rates = tokens.indices.mapNotNull { tokens.saleRateAt(it) }.distinct()
        if (rates.size > 1) return ParsedCommand.Unsupported("Указаны разные единицы цены. Уточните тариф или общую сумму.")
        rates.singleOrNull()
    } else tokens.zipWithNext().firstNotNullOfOrNull { (prefix, token) ->
        if (prefix.text == "за" && token.text != "единицу") Units.unit(token.text, true) else null
    }
    val ambiguousRate = command is ParsedCommand.AddExpense && command.needsPriceBasis ||
        command is ParsedCommand.AddSale && command.needsPriceBasis
    // Уточняем основание до пересчёта предполагаемой цены за грамм в цену за килограмм.
    val defaultUnit = if (ambiguousRate) unit else when (unit) {
        Suffix.GRAM -> Suffix.KILOGRAM
        Suffix.MILLILITRES -> Suffix.LITERS
        else -> null
    }
    // До ответа «500» сохраняем заявленные миллилитры или граммы. Пересчёт возможен
    // только вместе с количеством, в том числе для уже известного товара.
    val waitingForQuantity = when (command) {
        is ParsedCommand.AddSale -> command.count == null
        is ParsedCommand.AddExpense -> command.count == null
        is ParsedCommand.AddProduction -> command.count == null
        is ParsedCommand.AddAnimal -> false
    }
    // У отклонённого количества («−300 г по 250 за кг») сохраняем единицу тарифа.
    val keepUnit = waitingForQuantity && (tokens.declaredUnitIndex() != null || priorUnit != null)
    val target = if (keepUnit && unit != null) unit
        else catalogUnit ?: previousRateUnit ?: priceUnit?.suffix ?: defaultUnit
    val billedUnit = target ?: when (command) {
        is ParsedCommand.AddSale -> command.suffix
        is ParsedCommand.AddExpense -> command.suffix
        else -> null
    }
    if (unit != null && scope.isNotEmpty() && options.isEmpty()) return incompatible
    if (priceUnit != null && (priceUnit.suffix != billedUnit || priceUnit.multiplier != 1.0))
        return ParsedCommand.Unsupported("Неясна цена за единицу товара. Укажите общую сумму.")
    if (previousRateUnit != null && target != previousRateUnit && priceUnit == null)
        return ParsedCommand.Unsupported("Для другой единицы измерения укажите новую цену.")
    val oldRate = when (prior) {
        is ParsedCommand.AddSale -> prior.pricePerUnit
        is ParsedCommand.AddExpense -> prior.pricePerUnit
        else -> null
    }
    fun rateKnown(rate: Double?) = rate == null || priceUnit?.suffix == target ||
        oldRate != null && rate == oldRate && tokens.none { it.text == "по" || Units.isCurrencyWord(it.text) }

    fun convert(count: Double?, suffix: Suffix?): Double? {
        if (count == null || suffix == null || target == null || target == suffix) return count
        return Units.convert(count, suffix, target)
    }
    val result = when (command) {
        is ParsedCommand.AddSale -> {
            val converted = convert(command.count, command.suffix)
            if (command.count != null && converted == null) return incompatible
            if (converted != command.count && !rateKnown(command.pricePerUnit))
                return ParsedCommand.Unsupported("Укажите цену и количество в одной единице товара или общую сумму.")
            if (options.size > 1) return command.copy(productOrigin = options.map { it.origin }.distinct().singleOrNull(),
                productChoices = options, suffix = target ?: unit, count = converted)
            command.copy(count = converted, suffix = target ?: command.suffix,
                productOrigin = options.singleOrNull()?.origin ?: command.productOrigin, productChoices = emptyList())
        }
        is ParsedCommand.AddProduction -> {
            if (options.size > 1) return command.copy(suffix = null, productChoices = options)
            val converted = convert(command.count, command.suffix)
            if (command.count != null && converted == null) return incompatible
            command.copy(count = converted, suffix = target ?: command.suffix, productChoices = emptyList())
        }
        is ParsedCommand.AddExpense -> {
            if (tokens.any { it.text in setOf("мешок", "мешка", "мешков") })
                return command.copy(count = null, needsUnpackedQuantity = true)
            if (command.count == null && command.pricePerUnit == null) return command
            val converted = convert(command.count, command.suffix)
            if (command.count != null && converted == null || converted != command.count && !rateKnown(command.pricePerUnit))
                return incompatible
            command.copy(count = converted, suffix = target ?: command.suffix)
        }
        is ParsedCommand.AddAnimal -> command
    }
    val invalidPieces = when (result) {
        is ParsedCommand.AddProduction -> result.count?.let { !validQuantity(it, result.suffix) }
        is ParsedCommand.AddSale -> result.count?.let { !validQuantity(it, result.suffix) }
        is ParsedCommand.AddExpense -> result.count?.let { !validQuantity(it, result.suffix) }
        is ParsedCommand.AddAnimal -> false
    }
    if (invalidPieces == true) return result.invalidate(SlotIssue(MissingSlot.COUNT, "fractional_piece_count"))
    return result.checkPrice()
}

/** Сверка только после приведения количества к единице цены. Храним одно основание. */
private fun ParsedCommand.Write.checkPrice(): ParsedCommand.Write {
    val (quantity, rate, total) = when (this) {
        is ParsedCommand.AddSale -> Triple(count, pricePerUnit, priceTotal)
        is ParsedCommand.AddExpense -> Triple(count, pricePerUnit, priceTotal)
        else -> return this
    }
    if (rate == null || total == null || quantity == null) return this
    if (!rate.isFinite() || !total.isFinite() ||
        (rate.toBigDecimal() * quantity.toBigDecimal()).compareTo(total.toBigDecimal()) != 0
    ) return invalidate(SlotIssue(MissingSlot.PRICE, "conflicting_unit_and_total_price"))
    return when (this) {
        is ParsedCommand.AddSale -> copy(priceTotal = null)
        is ParsedCommand.AddExpense -> copy(priceTotal = null)
    }
}

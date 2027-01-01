package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix

private val correctionWords = setOf(
    "поправка", "уточнение", "исправь", "поменяй", "замени", "точнее", "поправь", "смени",
    "измени", "скорректируй", "заменить", "исправить", "изменилась", "вместо", "уточню",
    "сменить", "исправление", "уточняю"
)

internal fun isCorrection(words: List<String>): Boolean =
    words.first() == "нет" || words.any { it in correctionWords } ||
        words.take(2).any { w -> StopWords.NOTE_MARKERS.any(w::startsWith) } &&
        words.first() in setOf("добавь", "поставь", "убери", "удали", "впиши", "припиши", "примечание", "комментарий", "в") ||
        words.first() == "добавь" && words.getOrNull(1)?.startsWith("категори") == true

private data class PriceChange(val perUnit: Double?, val total: Double?, val ambiguous: Boolean = false)

/** При замене основания прежняя сумма или цена не переносится в новую карточку. */
private fun priceChange(
    words: List<String>, fill: ParsedCommand.AddSale, old: PriceChange, bare: Double?
): PriceChange {
    val amount = old.perUnit ?: old.total
    return when {
        bare != null -> PriceChange(bare, null, true)
        fill.priceTotal != null || fill.pricePerUnit != null ->
            PriceChange(fill.pricePerUnit, fill.priceTotal, fill.needsPriceBasis)
        amount != null && (words.any { it in setOf("всего", "итого", "сумма") } ||
            words.zipWithNext().any { (a, b) -> a == "за" && b in setOf("все", "весь") }) -> PriceChange(null, amount)
        amount != null && ("по" in words || words.zipWithNext().any { (a, b) -> a == "за" && Units.isUnitWord(b) }) ->
            PriceChange(amount, null)
        else -> old
    }
}

/** Обрабатываем только явно названные поля. Контекстное значение не может стать ценой или количеством по умолчанию. */
internal fun updateDraft(
    pending: ParsedCommand.Write, text: String, original: List<Token>, ctx: NluContext, edit: Boolean
): ParsedCommand {
    val result = applyCorrection(pending, text, original, ctx, edit)
    // У черновика одно поле ошибки. Вторая ошибка не должна скрыть первую:
    // при отказе диалог сохранит прежний черновик без частичных изменений.
    val old = pending.issue?.slot
    val next = (result as? ParsedCommand.Write)?.issue?.slot
    if (old != null && next != null && old != next) {
        return ParsedCommand.Unsupported("Исправьте сначала указанное поле или повторите команду целиком.")
    }
    return result
}

private fun applyCorrection(
    pending: ParsedCommand.Write, text: String, original: List<Token>, ctx: NluContext, edit: Boolean
): ParsedCommand {
    val missing = pending.missingSlot()
    val noteAt = original.indexOfFirst { token -> StopWords.NOTE_MARKERS.any(token.text::startsWith) }
    val note = when {
        noteAt < 0 -> pending.note
        original.first().text in setOf("убери", "удали") -> null
        else -> {
            val payload = original.drop(noteAt + 1)
            val start = when {
                payload.take(3).map { it.text } in listOf(
                    listOf("к", "этой", "продаже"), listOf("к", "этой", "покупке"),
                    listOf("к", "этому", "расходу"), listOf("к", "этой", "записи")
                ) && payload.getOrNull(3)?.text in setOf("поставь", "впиши", "добавь", "запиши") -> 4
                payload.take(2).map { it.text } in listOf(listOf("замени", "на"), listOf("измени", "на")) -> 2
                payload.firstOrNull()?.text in setOf("добавь", "впиши") -> 1
                payload.firstOrNull()?.text == "на" && original.first().text in correctionWords -> 1
                else -> 0
            }
            payload.drop(start).joinToString(" ") { it.text }.ifBlank { pending.note }
        }
    }
    val body = if (noteAt < 0) original else original.take(noteAt)
    if (edit && pending is ParsedCommand.AddProduction && pending.animal != null) {
        val instead = body.indexOfFirst { it.text == "вместо" }
        if (instead >= 0 && body.getOrNull(instead + 2)?.text in setOf("укажи", "поставь", "выбери") &&
            body.size == instead + 4 && EntityResolver.wordScore(body[instead + 1].text, pending.animal.name) >= 0.75) {
            // Проверили исходное имя. Только новое ищем в справочнике, сохраняя все совпадения.
            if (noteAt >= 0 || body.any { it.isNumber || it.isDate })
                return ParsedCommand.Unsupported("Измените животное отдельно от остальных полей.")
            val matches = EntityResolver.leaders(listOf(body.last().text), ctx.animals, 0.85) { it.name }.map { it.value }
            val changed = pending.copy(animal = matches.singleOrNull(), animalChoices = matches.takeUnless { it.size == 1 })
            return validateWrite(changed, text, body, ctx, pending)
        }
    }
    val tokens = if (edit && body.firstOrNull()?.text == "вместо" && body.any { it.text == "поставь" }) {
        body.dropWhile { it.text != "поставь" }.drop(1)
    } else if (edit) body.takeWhile { it.text != "не" }.dropWhile {
        it.text in correctionWords || it.text in setOf("нет", "а", "добавь", "убери")
    } else body
    val words = tokens.map { it.text }
    val calendar = RuDates.extractDate(tokens, ctx.today)
    val date = when {
        words.any { it.startsWith("вчерашн") } -> ctx.today.minusDays(1)
        words.any { it.startsWith("сегодняшн") } -> ctx.today
        else -> calendar?.value ?: pending.date
    }
    // Дата не может менять денежные поля, кличку или количество, даже если
    // календарное значение не распознано. Валидатор запросит исправление.
    if ((edit && words.any { it == "дату" || it == "дата" }) || missing == MissingSlot.DATE) {
        val otherField = words.any { word ->
            word in setOf("количество", "объем", "вес", "массу", "поголовье", "товар", "продукт", "название", "и") ||
                word.startsWith("цен") || word.startsWith("сумм") || word.startsWith("категори") ||
                word.startsWith("кличк") || StopWords.BUYER_MARKERS.any(word::startsWith)
        }
        if (noteAt >= 0 || otherField || calendar != null && tokens.indices.any { i ->
                i !in calendar.used && (tokens[i].isNumber || Units.isUnitWord(words[i]) || Units.isCurrencyWord(words[i]))
            }) return ParsedCommand.Unsupported("Измените дату отдельно от остальных полей.")
        val dated = when (pending) {
            is ParsedCommand.AddSale -> pending.copy(date = date)
            is ParsedCommand.AddExpense -> pending.copy(date = date)
            is ParsedCommand.AddAnimal -> pending.copy(date = date)
            is ParsedCommand.AddProduction -> pending.copy(date = date)
        }
        if (calendar == null && words.none { it.startsWith("сегодняшн") }) {
            return dated.withIssue(SlotIssue(MissingSlot.DATE, "invalid_calendar_date"))
        }
        return validateWrite(dated, text, tokens, ctx, pending)
    }
    val replace = edit && words.any { it in setOf("товар", "продукт", "название", "позицию", "продукцию") }
    val quantity = words.take(2) != listOf("за", "весь") &&
        words.any { it in setOf("объем", "вес", "массу", "масса", "количество", "кол-во", "число", "поголовье") }
    val buyerEdit = missing == MissingSlot.BUYER && !edit ||
        edit && words.any { w -> StopWords.BUYER_MARKERS.any(w::startsWith) }
    val unit = tokens.quantityUnit(sale = pending is ParsedCommand.AddSale)
    val productTokens = if (quantity && "на" in words && words.indexOf("на") < tokens.indexOfFirst { it.isNumber }) {
        tokens.drop(words.indexOf("на") + 1)
    } else if (words.take(2) == listOf("цену", "на")) {
        listOf(Token("цена")) + tokens.drop(2)
    } else if (replace || buyerEdit || quantity) tokens.dropWhile {
        it.text in setOf("товар", "продукт", "название", "позицию", "продукцию", "на", "объем", "вес",
            "массу", "масса", "количество", "кол-во", "число", "покупателя", "клиента", "заказчика")
    } else tokens
    val title = when (pending) {
        is ParsedCommand.AddSale -> pending.title
        is ParsedCommand.AddExpense -> pending.title
        is ParsedCommand.AddProduction -> pending.title
        is ParsedCommand.AddAnimal -> null
    }
    val categoryEdit = pending is ParsedCommand.AddExpense && edit && words.any { it.startsWith("категори") }
    if (!replace && !buyerEdit && !categoryEdit && title != null && words.mapNotNull(Lexicon::product).any {
            !normalizeRu(title).contains(normalizeRu(it.lemma))
        }) return ParsedCommand.Unsupported("Для замены товара назовите поле, например «Замени товар на сыр».")
    val extractor = SlotExtractor(productTokens, ctx)
    val updated = when (pending) {
        is ParsedCommand.AddSale, is ParsedCommand.AddExpense -> {
            val sale = pending as? ParsedCommand.AddSale
            val expense = pending as? ParsedCommand.AddExpense
            val currentCount = sale?.count ?: expense?.count
            val currentUnit = sale?.suffix ?: expense?.suffix
            val oldPrice = if (sale != null) PriceChange(sale.pricePerUnit, sale.priceTotal, sale.needsPriceBasis)
                else PriceChange(expense!!.pricePerUnit, expense.priceTotal, expense.needsPriceBasis)
            val fill = extractor.sale()
            val item = if (expense != null && (replace || title == null)) SlotExtractor(productTokens, ctx).expense() else null
            val nextTitle = if (replace || title == null) item?.title ?: fill.title else title
            val nextUnit = when {
                replace -> item?.suffix ?: fill.suffix
                unit != null -> unit
                currentUnit != null -> currentUnit
                fill.count != null -> fill.suffix
                else -> null
            }
            val changedUnit = replace && currentUnit != nextUnit
            val bare = fill.count?.takeIf { !quantity && unit == null && fill.priceTotal == null &&
                fill.pricePerUnit == null && missing in setOf(MissingSlot.PRICE, MissingSlot.PRICE_BASIS) }
            val price = when {
                fill.issue != null -> PriceChange(null, null)
                buyerEdit || quantity && fill.pricePerUnit == null && fill.priceTotal == null -> oldPrice
                else -> priceChange(words, fill, oldPrice, bare)
            }
            val grouped = pending.issue?.code == SlotExtractor.GROUP_PRICE
            if (grouped) {
                val perPiece = price.perUnit != null && words.zipWithNext().any { (prefix, unitWord) ->
                    prefix == "за" && Units.unit(unitWord, true) == UnitMatch(Suffix.PIECES)
                }
                if (price.ambiguous || price.total == null && !perPiece) {
                    return ParsedCommand.Clarify("price_basis", SlotExtractor.GROUP_PRICE,
                        "Назовите сумму за всю партию или цену за одну штуку вместе с числом.")
                }
            }
            val count = when {
                bare != null || buyerEdit || words.any { it.startsWith("цен") || it.startsWith("сумм") } && !quantity -> currentCount
                fill.count != null -> fill.count
                changedUnit -> null
                else -> currentCount
            }
            val perUnit = price.perUnit.takeUnless { changedUnit && price === oldPrice }
            val issue = if (bare == null) fill.issue ?: pending.issue.takeUnless { grouped }
                else SlotIssue(MissingSlot.PRICE_BASIS, "bare_number_price_basis_unknown")
            if (sale != null) {
                val choices = EntityResolver.namedBuyers(words, sale.buyerChoices)
                val buyer = choices.singleOrNull() ?: fill.buyer.takeIf { buyerEdit || missing == MissingSlot.BUYER }
                if (buyerEdit && buyer == null && fill.buyerChoices.isEmpty()) {
                    return sale.copy(issue = SlotIssue(MissingSlot.BUYER, "missing_buyer_id"))
                }
                sale.copy(
                    date = date, note = note, count = count, suffix = nextUnit, title = nextTitle,
                    titleResolved = if (replace || title == null) fill.titleResolved else sale.titleResolved,
                    productOrigin = if (replace) null else sale.productOrigin,
                    productChoices = if (replace) emptyList() else sale.productChoices,
                    buyer = if (buyerEdit || fill.buyerChoices.isNotEmpty()) buyer else buyer ?: sale.buyer,
                    buyerChoices = when {
                        buyer != null -> emptyList()
                        buyerEdit || fill.buyerChoices.isNotEmpty() -> fill.buyerChoices
                        else -> sale.buyerChoices
                    },
                    pricePerUnit = perUnit, priceTotal = price.total, needsPriceBasis = price.ambiguous,
                    issue = issue.takeUnless { it?.slot == MissingSlot.BUYER && buyer != null }
                )
            } else {
                requireNotNull(expense)
                val categoryIndex = words.indexOfFirst { it.startsWith("категори") }
                val category = if (categoryIndex < 0) expense.category else {
                    val raw = words.drop(categoryIndex + 1).dropWhile { it == "на" }.firstOrNull()
                        ?: return ParsedCommand.Unsupported("Укажите категорию расхода.")
                    EntityResolver.bestWord(raw, ctx.expenseCategories, 0.85) { it }?.value ?: raw.capitalizeRu()
                }
                expense.copy(
                    category = category,
                    date = date, note = note, count = count, suffix = nextUnit, title = nextTitle,
                    titleResolved = item?.titleResolved ?: expense.titleResolved,
                    needsUnpackedQuantity = expense.needsUnpackedQuantity && (unit == null || fill.count == null),
                    pricePerUnit = perUnit, priceTotal = price.total, needsPriceBasis = price.ambiguous, issue = issue
                )
            }
        }
        is ParsedCommand.AddProduction -> {
            val fill = extractor.production()
            val pool = pending.animalChoices?.ifEmpty { ctx.animals }.orEmpty()
            val animal = pool.filter { candidate ->
                words.any { EntityResolver.wordScore(it, candidate.name) >= 0.75 ||
                    EntityResolver.wordScore(it, candidate.type) >= 0.9 }
            }.singleOrNull() ?: fill.animal
            pending.copy(
                date = date, note = note,
                title = if (replace) fill.title else pending.title ?: fill.title,
                count = fill.count ?: pending.count.takeUnless { replace && pending.suffix != fill.suffix },
                suffix = if (replace) fill.suffix else unit ?: pending.suffix ?: fill.suffix,
                animal = animal ?: pending.animal,
                animalChoices = if (animal != null) null else fill.animalChoices ?: pending.animalChoices,
                productChoices = if (replace) emptyList() else pending.productChoices,
                titleResolved = if (replace || pending.title == null) fill.titleResolved else pending.titleResolved
            )
        }
        is ParsedCommand.AddAnimal -> {
            val nameEdit = words.any { it.startsWith("кличк") || it == "имя" } || missing == MissingSlot.ANIMAL_NAME
            val contrast = words.zipWithNext().indexOfLast { (link, verb) ->
                link == "а" && verb in setOf("надо", "нужно", "зови", "запиши")
            }
            val fill = if (edit && nameEdit && contrast >= 0) {
                val replacement = tokens.drop(contrast + 2)
                if (contrast == 0 || replacement.size != 1 || tokens.any { it.isNumber || it.isDate } ||
                    pending.name?.let { EntityResolver.wordScore(words[contrast - 1], it) >= 0.85 } != true)
                    return ParsedCommand.Unsupported("Укажите новую кличку отдельно.")
                SlotExtractor(replacement, ctx).animal(intentHasPurchase = false)
            } else extractor.animal(intentHasPurchase = false)
            val countEdit = quantity || missing == MissingSlot.HEAD_COUNT || unit == Suffix.HEADS
            val nextCount = if (countEdit && productTokens.any { it.isNumber } && fill.priceTotal == null)
                fill.count else pending.count
            val rate = if (fill.priceTotal != null) fill.purchaseRate else pending.purchaseRate?.takeIf {
                pending.count == 0 || it * pending.count == pending.priceTotal
            }
            pending.copy(
                date = date, note = note, count = nextCount,
                name = when {
                    nextCount > 1 -> null
                    nameEdit -> fill.name ?: pending.name
                    else -> pending.name
                },
                type = pending.type ?: fill.type,
                species = if (pending.type == null) fill.species else pending.species,
                sex = pending.sex ?: fill.sex,
                purchaseRate = rate,
                priceTotal = rate?.times(nextCount) ?: fill.priceTotal ?: pending.priceTotal,
                issue = fill.issue ?: pending.issue
            )
        }
    }
    if (updated == pending && missing == null && tokens.originHint() == null)
        return ParsedCommand.Unsupported("Не понял исправление. Повторите команду с нужными значениями.")
    return validateWrite(updated, if (noteAt >= 0) body.joinToString(" ") { it.text } else text, tokens, ctx, pending)
}

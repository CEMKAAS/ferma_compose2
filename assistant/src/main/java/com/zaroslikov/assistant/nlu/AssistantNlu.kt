package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.quantityFamily

/** Разбор одного хода. Черновик и актуальная карточка принадлежат вызывающему чату. */
class AssistantNlu {
    fun parse(text: String, ctx: NluContext, pending: ParsedCommand.Write? = null): ParsedCommand {
        val tokens = tokenizeRu(text)
        val words = tokens.map { it.text }
        if (words.isEmpty()) return ParsedCommand.Unknown(text)
        val edit = pending != null && (isCorrection(words) || editsField(words) ||
            pending is ParsedCommand.AddSale && tokens.none { it.isNumber } && editsBuyer(words))
        guardTurn(text, tokens, edit, pending != null)?.let { return it }
        if (SlotExtractor.quotedFieldHasParameters(text, ctx.today))
            return ParsedCommand.Unsupported("Укажите количество, единицу, сумму и дату отдельно от названия.")
        if (pending == null && isCorrection(words)) return ParsedCommand.Unknown(text, "no_pending_to_correct")
        if (pending != null && (words.first() in setOf("оставь", "оставим", "повтори", "верни") &&
                    words.any { it.startsWith("карточ") || it.startsWith("перв") || it.startsWith("прежн") } ||
                    words.first() in setOf("сохранено", "записано") ||
                    !edit && tokens.none { it.isNumber } && ("подтверждаю" in words ||
                        words.first() == "оставь" || words.first() == "да" && words.any { it.startsWith("оставл") || it.startsWith("правильн") })))
            return ParsedCommand.Confirm

        val action = tokens.takeWhile { t -> StopWords.NOTE_MARKERS.none(t.text::startsWith) }
        val intent = classifyTurn(action, action.map { it.text })
        ParseTrace.current?.intent = intent
        if (intent == IntentType.HELP && words.first() in setOf("как", "где", "почему", "что"))
            return ParsedCommand.Help
        if (!edit && intent == IntentType.CONFIRM) return ParsedCommand.Confirm
        if (!edit && intent == IntentType.CANCEL) return ParsedCommand.Cancel
        if (!edit && intent != IntentType.ANALYSIS && intent != IntentType.HELP && IntentClassifier.isAnimalUnsupported(action)) {
            return ParsedCommand.Unsupported(
                "Продажу, забой и падёж животных оформите в карточке животного.",
                if (words.any { it.startsWith("прода") }) "animal_sale_not_supported" else "animal_death_not_supported"
            )
        }
        val addingNote = edit && action.size < tokens.size && action.all {
            it.text in setOf("добавь", "поставь", "впиши", "убери")
        }
        val newAction = !addingNote && action.any { token ->
            val w = token.text
            !w.startsWith("покупател") && !w.startsWith("покупн") && !w.startsWith("куплен") &&
                !(edit && (w.startsWith("продаж") || w.startsWith("расход") || w.startsWith("покупк") ||
                    w == "добавь" && words.any { it.startsWith("категори") })) &&
                (IntentWords.startsWithAny(w, IntentWords.EXPENSE) ||
                    IntentWords.startsWithAny(w, IntentWords.SALE) ||
                    IntentWords.startsWithAny(w, IntentWords.PRODUCTION))
        }
        if (pending != null && (!newAction || continuesQuantity(pending, action)) &&
            (edit || pending.missingSlot() != null && isSlotFill(tokens, intent, pending))) {
            ParseTrace.current?.correction = edit
            // В «в примечание ...» до границы примечания остаётся лишь предлог, не буква покупателя.
            val fields = if (action.size < tokens.size && action.singleOrNull()?.text == "в") emptyList() else action
            return checkSale(updateDraft(pending, text, tokens, ctx, edit), ctx, fields)
        }

        val extractor = SlotExtractor(tokens, ctx, text)
        val parsed = when (intent) {
            IntentType.ADD_PRODUCTION -> extractor.production()
            IntentType.ADD_SALE -> extractor.sale()
            IntentType.ADD_EXPENSE -> extractor.expense()
            IntentType.ADD_ANIMAL -> extractor.animal(intentHasPurchase = words.any { it.startsWith("купи") })
            IntentType.ANALYSIS -> return analysis(extractor.analysis(), ctx, tokens)
            IntentType.HELP -> return ParsedCommand.Help
            IntentType.CONFIRM -> return ParsedCommand.Confirm
            IntentType.CANCEL -> return ParsedCommand.Cancel
            IntentType.UNKNOWN -> return ParsedCommand.Unknown(text, "uninterpretable_input")
        }
        val checked = checkSale(validateWrite(parsed, text, tokens, ctx), ctx, action)
        if (pending == null || checked !is ParsedCommand.Write) return checked
        if (checked == pending && pending.missingSlot() == null) return ParsedCommand.Confirm
        return ParsedCommand.Clarify(
            "pending_action", "resolve_existing_pending_before_new_write",
            "Уже есть незавершённая команда. Скажите «Оставь первую карточку» или «Отмени». После отмены повторите новую команду.",
            listOf("cancel_existing", "keep_existing")
        )
    }

    private fun editsBuyer(words: List<String>) =
        words.first() in setOf("покупатель", "клиент", "заказчик") ||
            words.zipWithNext().any { (verb, field) ->
                verb in setOf("впиши", "укажи", "поставь") && field in setOf("покупателя", "клиента", "заказчика")
            }

    private fun editsField(words: List<String>): Boolean {
        val field = words.first() in setOf("цена", "цену", "сумма", "сумму", "дату", "дата", "вес", "объем",
            "количество", "кличка", "категория", "поголовье", "примечание", "название")
        return field && words.any { it in setOf("поставь", "была", "было", "на", "за", "все-таки", "деле") } ||
            words.zipWithNext().any { (verb, target) -> verb == "перенеси" && target == "дату" } ||
            words.first() in setOf("поставь", "перенеси", "укажи") && words.any { it == "дату" || it.endsWith("числом") } ||
            words.first().startsWith("уточня") || words.take(2) == listOf("общая", "сумма") ||
            words.first() == "сделай" && words.drop(1).all { it.first().isDigit() || Units.isUnitWord(it) }
    }

    // Уточнение с глаголом допустимо только для того же действия и без второго товара.
    private fun continuesQuantity(pending: ParsedCommand.Write, action: List<Token>): Boolean {
        if (pending.missingSlot() != MissingSlot.COUNT) return false
        val answer = when (pending) {
            is ParsedCommand.AddSale -> action.takeIf {
                it.firstOrNull()?.text in setOf("продал", "продали", "продала")
            }?.drop(1)
            is ParsedCommand.AddProduction -> action.dropWhile {
                it.text in setOf("я", "мы", "измерил", "измерила", "измерили", "взвесил", "взвесила", "взвесили")
            }.takeIf { it.firstOrNull()?.text in setOf("получилось", "получился", "получилась") }?.drop(1)
            else -> null
        } ?: return false
        return answer.size in 1..2 && answer.first().isNumber &&
            (answer.size == 1 || Units.isUnitWord(answer.last().text))
    }

    private fun checkSale(command: ParsedCommand, ctx: NluContext, action: List<Token>): ParsedCommand {
        if (command !is ParsedCommand.AddSale || command.issue != null) return command
        val buyer = command.buyer
        val qualifiers = EntityResolver.buyerQualifiers(action.map { it.text })
        val unresolved = if (buyer != null) buyer !in ctx.buyers || !EntityResolver.matchesQualifiers(qualifiers, buyer) else
            command.buyerChoices.isEmpty() && (qualifiers.isNotEmpty() ||
                action.any { IntentWords.startsWithAny(it.text, IntentWords.SALE_CONTEXT) })
        if (unresolved) {
            return command.copy(issue = SlotIssue(MissingSlot.BUYER, "missing_buyer_id"))
        }
        if (command.title != null && command.productOrigin == null && command.productChoices.isEmpty() &&
            (action.originHint() != null || !command.titleResolved))
            return command.copy(title = null)
        return command
    }

    private fun classifyTurn(tokens: List<Token>, words: List<String>): IntentType {
        if (words.isEmpty()) return IntentType.UNKNOWN
        fun has(vararg starts: String) = words.any { w -> starts.any(w::startsWith) }
        val asksForData = has("како", "кака", "каки", "скольк", "покаж", "сверить", "подведи") ||
            words.any { it in setOf("дай", "назови", "узнать", "нужна", "нужен") }
        val report = has("сводк", "поголов", "финанс", "надой", "прода", "произвед", "производств") ||
            words.any { it in setOf("выход", "выхода", "объем", "итог", "количество") }
        val record = has("запиш", "внес", "добав", "занес", "оформ", "созда", "заведи")
        val saleEntry = "продажу" in words && record || "продаж" in words && "поставь" in words ||
            has("выкупил") && has("покупател", "клиент", "магазин")
        return when {
            has("объясни", "научи") && "как" in words || words.take(2) == listOf("каким", "образом") ||
                words.zipWithNext().any { (question, verb) ->
                    question in setOf("как", "где") && verb in setOf("оформить", "записать", "внести", "добавить", "изменить", "исправить")
                } -> IntentType.HELP
            !record && (asksForData && report || has("численност", "отчет", "статистик")) -> IntentType.ANALYSIS
            saleEntry && !asksForData && !has("отчет", "остат", "сводк") &&
                words.first() !in setOf("как", "где", "почему", "что") -> IntentType.ADD_SALE
            "поголовье" in words && has("внес", "добав", "запиш", "заведи") && !has("скольк", "покаж") -> IntentType.ADD_ANIMAL
            has("скольк", "покаж", "поголовье", "сводк", "остат", "выручк") ||
                "расходы" in words && !record && !has("купи") -> IntentType.ANALYSIS
            words.first() in setOf("как", "где", "почему", "что") -> IntentType.HELP
            words.any { it == "продажу" || it == "продажа" || it.startsWith("продан") || it.startsWith("продал") } ||
                has("взял", "отдал") && has("покупател", "клиент", "магазин") -> IntentType.ADD_SALE
            "сбор" in words && (has("запиш", "внес") || "от" in words && has("групп")) ||
                "журнал" in words && "продукции" in words -> IntentType.ADD_PRODUCTION
            "животное" in words && has("добав", "внес", "запиш") -> IntentType.ADD_ANIMAL
            "оплата" in words || "услугу" in words && has("внес", "запиш") -> IntentType.ADD_EXPENSE
            else -> IntentClassifier.classify(tokens)
        }
    }

    private fun isSlotFill(tokens: List<Token>, intent: IntentType, pending: ParsedCommand.Write): Boolean {
        if (tokens.originHint() != null && tokens.size <= 2) return true
        if (intent == IntentType.ANALYSIS || intent == IntentType.HELP) return false
        if (tokens.size <= 9) return true
        // Развёрнутый ответ о выборе из списка должен однозначно назвать одного из предложенных.
        if (pending !is ParsedCommand.AddSale || pending.missingSlot() != MissingSlot.BUYER) return false
        val words = tokens.map { it.text }
        return "выбери" in words && tokens.none { it.isDate || Units.isCurrencyWord(it.text) || Units.isUnitWord(it.text) } &&
            EntityResolver.namedBuyers(words, pending.buyerChoices).size == 1
    }

    internal fun analysis(
        q: ParsedCommand.Analysis, ctx: NluContext, tokens: List<Token>, choices: List<KnownProduct> = emptyList()
    ): ParsedCommand {
        if (q.kind == AnalysisKind.SALES && !q.periodExplicit && q.product == null) {
            return ParsedCommand.Clarify("period", "missing_analysis_period", "За какой период показать продажи?", analysis = q)
        }
        val origin = when (q.kind) {
            AnalysisKind.PRODUCTION -> ProductOrigin.ADD
            AnalysisKind.EXPENSES -> ProductOrigin.EXPENSES
            AnalysisKind.SALES -> if (tokens.map { it.text } == listOf("без", "списания")) {
                ProductOrigin.SALE
            } else tokens.originHint()
            else -> tokens.originHint()
        }
        val byTitle = ctx.productTitles.filter { it.title == q.product && (choices.isEmpty() || it in choices) }
        if (choices.isNotEmpty() && byTitle.isEmpty())
            return ParsedCommand.Unsupported("Товара больше нет в справочнике. Повторите вопрос.")
        val products = byTitle.filter {
            (origin == null || it.origin == origin) &&
                (q.kind == AnalysisKind.SALES || it.origin != ProductOrigin.SALE)
        }
        if (byTitle.isNotEmpty() && products.isEmpty()) {
            return ParsedCommand.Unsupported("Такого товара с указанным происхождением нет в проекте.")
        }
        val unit = tokens.quantityUnit() ?: tokens.firstNotNullOfOrNull { Units.unit(it.text, true)?.suffix }
        if (tokens.any { it.text.startsWith("короб") }) {
            return ParsedCommand.Unsupported("Не знаю размер коробки. Укажите единицу из справочника.")
        }
        val selected = products.filter { unit == null || it.suffix.quantityFamily() == unit.quantityFamily() }
            .distinctBy { it.origin to it.suffix.quantityFamily() }
        val origins = selected.map { it.origin }.distinct()
        return when {
            origins.size > 1 -> ParsedCommand.Clarify(
                "product_id", "ambiguous_origin", "Какой товар показать — " + origins.joinToString(" или ") {
                    when (it) {
                        ProductOrigin.ADD -> "свой"
                        ProductOrigin.EXPENSES -> "покупной"
                        ProductOrigin.SALE -> "без списания"
                    }
                } + "?", products = selected, analysis = q
            )
            selected.size > 1 -> ParsedCommand.Clarify(
                "unit", "ambiguous_unit", "Уточните единицу товара: " +
                    selected.joinToString(" или ") { Units.label(it.suffix) }, products = selected, analysis = q
            )
            selected.isEmpty() && products.isNotEmpty() -> ParsedCommand.Clarify(
                "unit", "incompatible_unit", "Укажите единицу товара из справочника.", products = products, analysis = q
            )
            else -> q.copy(selectedProduct = selected.singleOrNull())
        }
    }
}

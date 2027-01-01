package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.quantityFamily

/** Разбор одного хода. Черновик и актуальная карточка принадлежат вызывающему чату. */
class AssistantNlu {
    fun parse(text: String, ctx: NluContext, pending: ParsedCommand.Write? = null): ParsedCommand {
        val raw = tokenizeRu(separateProductLabel(text, ctx))
        val tokens = if (pending == null) raw.withoutRepeatedSaleQuantity(text, ctx) else raw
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
            return checkSale(updateDraft(pending, text, tokens, ctx, edit), ctx, fields, text)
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
        val checked = checkSale(validateWrite(parsed, text, tokens, ctx), ctx, action, text)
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

    private fun checkSale(command: ParsedCommand, ctx: NluContext, action: List<Token>, text: String): ParsedCommand {
        if (command !is ParsedCommand.AddSale || command.issue != null) return command
        if (action.hasAmbiguousBatchTotal(text, command.count)) {
            return ParsedCommand.Clarify("price", "ambiguous_batch_total",
                "Уточните сумму за всю партию. Назовите количество один раз и напишите сумму без пробелов.")
        }
        val buyer = command.buyer
        // В обороте «обошлось покупателю в … рублей» предлог «в» не является инициалом.
        val buyerFields = action.filterIndexed { i, _ -> !action.genericCostBuyer(i) }
        val qualifiers = EntityResolver.buyerQualifiers(buyerFields.map { it.text })
        val unresolved = if (buyer != null) buyer !in ctx.buyers || !EntityResolver.matchesQualifiers(qualifiers, buyer) else
            command.buyerChoices.isEmpty() && (qualifiers.isNotEmpty() ||
                buyerFields.indices.any { i ->
                    IntentWords.startsWithAny(buyerFields[i].text, IntentWords.SALE_CONTEXT) &&
                        !(buyerFields.getOrNull(i - 1)?.text in deliveryVerbs && buyerFields[i].text in recipients &&
                            (buyerFields.getOrNull(i + 1)?.text in setOf("по", "за") ||
                                buyerFields.getOrNull(i + 1)?.isNumber == true &&
                                buyerFields.getOrNull(i + 2)?.text?.let(Units::isUnitWord) == true &&
                                (command.pricePerUnit != null || command.priceTotal != null)))
                })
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
        val saleProceeds = words.zipWithNext().any { (from, source) ->
            from in setOf("с", "от") && source == "продажи"
        } && has("получил", "поступил", "выручил", "зачислен")
        val revenueEntry = (saleProceeds || has("выручк") && (has("продал", "продан") || has("продаж") && record)) &&
            words.any(Units::isCurrencyWord) && tokens.count { it.isNumber } >= 2
        val productionLabel = words.any {
            IntentWords.startsWithAny(it, IntentWords.PRODUCTION_LABELS) || IntentWords.isProductionResult(it)
        }
        val entry = !asksForData && words.first() !in setOf("как", "где", "почему", "что") &&
            !has("отчет", "остат", "сводк", "статистик", "сравн", "анализ", "средн", "баланс", "финанс")
        return when {
            has("объясни", "научи") && "как" in words || words.take(2) == listOf("каким", "образом") ||
                words.zipWithNext().any { (question, verb) ->
                    question in setOf("как", "где") && verb in setOf("оформить", "записать", "внести", "добавить", "изменить", "исправить")
                } -> IntentType.HELP
            "продать" in words && "сколько" in words -> IntentType.HELP
            record && words.zipWithNext().any { (verb, amount) ->
                verb in setOf("запиши", "внеси", "занеси", "зафиксируй") && amount == "сколько"
            } && has("собрал", "произвел", "изготовил", "надоил") && IntentClassifier.features(tokens).hasQuantity &&
                !has("покаж", "сводк", "отчет", "прода", "расход", "остат") -> IntentType.ADD_PRODUCTION
            !record && (asksForData && report || has("численност", "отчет", "статистик")) -> IntentType.ANALYSIS
            entry && (saleEntry || revenueEntry) -> IntentType.ADD_SALE
            "поголовье" in words && has("внес", "добав", "запиш", "заведи") && !has("скольк", "покаж") -> IntentType.ADD_ANIMAL
            has("скольк", "покаж", "поголовье", "сводк", "остат", "выручк") ||
                "расходы" in words && !record && !has("купи") -> IntentType.ANALYSIS
            words.first() in setOf("как", "где", "почему", "что") -> IntentType.HELP
            words.any { it == "продажу" || it == "продажа" || it.startsWith("продан") || it.startsWith("продал") } ||
                has("взял", "отдал") && has("покупател", "клиент", "магазин") ||
                words.zipWithNext().any { (verb, recipient) -> verb in deliveryVerbs && recipient in recipients } &&
                    IntentClassifier.features(tokens).hasPrice -> IntentType.ADD_SALE
            "сбор" in words && (has("запиш", "внес") || "от" in words && has("групп")) ||
                "журнал" in words && "продукции" in words -> IntentType.ADD_PRODUCTION
            "животное" in words && has("добав", "внес", "запиш") -> IntentType.ADD_ANIMAL
            "оплата" in words || "услугу" in words && has("внес", "запиш") -> IntentType.ADD_EXPENSE
            entry && productionLabel && IntentClassifier.features(tokens).hasQuantity &&
                words.none { Units.isCurrencyWord(it) || IntentWords.startsWithAny(it, IntentWords.EXPENSE) ||
                    IntentWords.startsWithAny(it, IntentWords.SALE) } &&
                (!has("склад") || has("поступил", "поступлен", "принял", "оприход")) -> IntentType.ADD_PRODUCTION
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

// В «за все 12, 180 рублей» токенизатор может объединить повтор количества и сумму.
// Цифры подряд, а также «1 180» при количестве 12 остаются обычными суммами.
private val groupedBatchAmount = Regex("""(?<!\p{L})за[^\p{L}\d]+все[^\p{L}\d]+(\d{1,3})([^\p{L}\d]+)\d{3}(?!\d)""")

private fun List<Token>.hasAmbiguousBatchTotal(text: String, count: Double?): Boolean {
    if (indices.none { i -> this[i].text == "все" && getOrNull(i - 1)?.text == "за" &&
            (getOrNull(i + 1)?.number ?: 0.0) >= 1000 && getOrNull(i + 2)?.text?.let(Units::isCurrencyWord) == true
        }) return false
    return groupedBatchAmount.findAll(normalizeRu(text)).any { match ->
        match.groupValues[1].toDouble() == count || match.groupValues[2].any { !it.isWhitespace() }
    }
}

/** «За все N» повторяет количество только у одной полностью измеренной продажи. */
internal fun List<Token>.withoutRepeatedSaleQuantity(text: String, ctx: NluContext): List<Token> {
    fun word(i: Int) = getOrNull(i)?.text
    val repeat = indices.singleOrNull { this[it].isNumber && word(it - 2) == "за" && word(it - 1) == "все" }
        ?: return this
    if (text.any { !it.isLetterOrDigit() && !it.isWhitespace() && it !in ",.₽" } ||
        any { it.precisionLost }) return this

    val sale = indices.singleOrNull { IntentWords.hasSaleAction(listOf(this[it].text)) } ?: return this
    val item = indices.singleOrNull { Lexicon.product(this[it].text) != null } ?: return this
    val product = Lexicon.product(this[item].text) ?: return this
    if (ctx.productTitles.singleOrNull { it.title == product.lemma }?.suffix != product.defaultSuffix) return this
    val money = indices.singleOrNull { Units.isCurrencyWord(this[it].text) } ?: return this
    val amount = money - 1
    if (amount == repeat || Units.currency(this[money].text) != ctx.currency ||
        getOrNull(amount)?.number?.let { it > 0 && it.isFinite() } != true) return this
    val date = RuDates.extractDate(this, ctx.today)?.used.orEmpty()
    if (repeat in date || amount in date) return this
    val quantity = indices.singleOrNull { this[it].isNumber && it != repeat && it != amount && it !in date } ?: return this
    val count = this[quantity].number ?: return this
    if (count <= 0 || count % 1.0 != 0.0 || count != this[repeat].number) return this

    val fields = mutableSetOf(sale, item, amount, money, quantity, repeat - 2, repeat - 1, repeat)
    for (number in listOf(quantity, repeat)) {
        val unit = word(number + 1)?.let { Units.unit(it, true) }
        if (unit == null && product.defaultSuffix == Suffix.PIECES) continue
        if (unit != UnitMatch(product.defaultSuffix)) return this
        fields += number + 1
    }
    // Неизвестная единица, вторая операция и оговорки требуют обычного разбора без сокращений.
    if (indices.any { it !in fields && it !in date && this[it].text !in saleFillers }) return this
    return filterIndexed { i, _ -> i != repeat && !(i == repeat + 1 && Units.isUnitWord(this[i].text)) }
}

private val saleFillers = setOf("я", "мы", "запиши", "внеси", "занеси", "оформи", "пожалуйста", "итого", "всего")

private val deliveryVerbs = setOf("ушел", "ушла", "ушло", "ушли", "отдал", "отдала", "отдали")
private val costVerbs = setOf("обошелся", "обошлась", "обошлось", "обошлись")
private val recipients = setOf("покупателю", "клиенту", "заказчику")

/** Между обозначением покупателя, глаголом оплаты и суммой нет имени. */
internal fun List<Token>.genericCostBuyer(index: Int): Boolean {
    val who = getOrNull(index)?.text ?: return false
    val next = getOrNull(index + 1)?.text
    val recipient = who in recipients && getOrNull(index - 1)?.text in costVerbs && next == "в"
    val payer = who in setOf("покупатель", "клиент", "заказчик") &&
        next in setOf("заплатил", "оплатил", "внес", "отдал")
    if (payer && getOrNull(index + 2)?.text == "за" &&
        getOrNull(index + 3)?.text in setOf("весь", "всю", "все") &&
        getOrNull(index + 4)?.text in setOf("товар", "объем", "партию", "ящик", "мешок", "заказ") &&
        (index + 5 until lastIndex).any { this[it].isNumber && Units.isCurrencyWord(this[it + 1].text) }
    ) return true
    return (recipient || payer) && getOrNull(index + 2)?.isNumber == true &&
        getOrNull(index + 3)?.text?.let(Units::isCurrencyWord) == true
}

/** Тире отделяет подпись от количества. Дефис, минус и тире без пробелов оставляем без изменений. */
private fun separateProductLabel(text: String, ctx: NluContext): String {
    val dash = text.indexOf(" — ")
    if (dash <= 0) return text
    val heading = normalizeRu(text.substring(0, dash)).substringAfterLast(". ").replaceFirst(labelPrefix, "")
    // Уточнения описывают продукцию, но не превращают глагол перед тире в подпись.
    // Проверяем слова целиком, не полагаясь на границы кириллических слов в Regex.
    val qualifiers = setOf("свежий", "свежая", "свежее", "свежие", "собственного", "собственной",
        "собственный", "собственная", "собственное", "собственные", "своего", "своей", "своя", "свой")
    val label = heading.split(Regex("""[,\s]+""")).filterNot { it in qualifiers }.joinToString(" ")
    if (ctx.productTitles.none { normalizeRu(it.title) == heading } && !isProductionLabel(label, ctx)) return text
    val amount = labelAmount.find(normalizeRu(text.substring(dash + 3))) ?: return text
    if (!Units.isUnitWord(normalizeRu(amount.groupValues[1]))) return text
    return text.replaceRange(dash + 1, dash + 2, " ")
}

private fun isProductionLabel(label: String, ctx: NluContext): Boolean {
    val words = label.split(Regex("""\s+"""))
    fun product(word: String) = Lexicon.product(word) != null || ctx.productTitles.any { normalizeRu(it.title) == word }
    // У просьбы о записи допускаем описание до глагола. После него нужна именная
    // группа, обозначающая результат или измерение, а не произвольное действие.
    val request = words.indexOfLast { it in recordVerbs }
    if (request >= 0 && words.any(::product)) {
        val subject = words.drop(request + 1)
        if (subject.any { it in receiptNouns } && subject.last() !in receiptLinks &&
            subject.all { it in receiptNouns || it in receiptLinks || it in receiptDetails || product(it) }
        ) return true
    }
    if (words.none { IntentWords.startsWithAny(it, IntentWords.PRODUCTION_LABELS) || IntentWords.isProductionResult(it) }) return false
    if (words.any(IntentWords::isProductionResult) && words.none(::product)) return false
    return words.all { word ->
        IntentWords.startsWithAny(word, IntentWords.PRODUCTION_LABELS) || IntentWords.isProductionResult(word) ||
            word in setOf("за", "на", "вчера", "сегодня", "утро", "день", "вечер", "смену", "итог", "результат") ||
            product(word)
    }
}

private val recordVerbs = setOf("внеси", "добавь", "занеси", "запиши", "зафиксируй", "отметь", "учти")
private val receiptNouns = setOf("сбор", "урожай", "урожая", "выпуск", "выход", "надой", "продукцию",
    "производство", "вес", "массу", "объем", "результат", "партию")
private val receiptLinks = setOf("в", "из", "за", "на", "после")
private val receiptDetails = setOf("журнал", "учет", "продукции", "сегодня", "вчера", "день", "смену",
    "утренний", "вечерний", "чистый", "общий", "готовой", "последней", "партии", "варки")
private val labelPrefix = Regex("""^(?:продажа|продукция|покупка):\s*""")
private val labelAmount = Regex("""^(?:получилось\s+)?\d+(?:[.,]\d+)?\s*(\p{L}+)(?=$|[\s.,!?])""")

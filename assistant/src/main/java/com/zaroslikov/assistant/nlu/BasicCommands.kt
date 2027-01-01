package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix

/** Проверяем предложение до перехода диалога. Скрыть уже созданную кнопку недостаточно. */
internal fun checkedFarmCommand(
    text: String,
    parsed: ParsedCommand,
    ctx: NluContext,
    prior: Dialogue,
    basicTrial: Boolean
): ParsedCommand {
    if (!basicTrial && parsed !is ParsedCommand.Write && parsed != ParsedCommand.Confirm) return parsed
    if (!basicTrial && parsed is ParsedCommand.AddAnimal) return parsed
    if (parsed is ParsedCommand.Analysis || parsed is ParsedCommand.AddAnimal ||
        parsed is ParsedCommand.Clarify && parsed.analysis != null) return ParsedCommand.Help
    if (parsed !is ParsedCommand.Write && parsed != ParsedCommand.Confirm) return parsed
    val raw = tokenizeRu(text)
    val tokens = if (prior.write == null && parsed is ParsedCommand.AddSale)
        raw.withoutRepeatedSaleQuantity(text, ctx) else raw
    val fields = tokens.takeWhile { t -> StopWords.NOTE_MARKERS.none(t.text::startsWith) }
    val words = fields.map { it.text }
    val date = RuDates.extractDate(fields, ctx.today)?.used.orEmpty()
    val values = fields.filterIndexed { i, _ -> i !in date }
    val measuredBatch = parsed is ParsedCommand.AddSale && fields.measuredSaleBatch(ctx)
    // Проверяем новые значения и при исправлении. Сведения из черновика повторять не нужно.
    if (parsed is ParsedCommand.Write || parsed == ParsedCommand.Confirm && prior.write != null) {
        val actionText = if (fields.size == tokens.size) text else text.substringBeforeNote()
        if (values.hasEstimate(actionText) || values.indices.any { i ->
                values[i].text == "нет" && values.getOrNull(i - 1)?.isNumber == true &&
                    values.getOrNull(i + 1)?.isNumber == true
            }) return uncertainAmount()
        val packageCount = values.any { it.isNumber } && (parsed !is ParsedCommand.AddExpense ||
            parsed.count != null || values.zipWithNext().any { (a, b) ->
                a.isNumber && IntentWords.startsWithAny(b.text, packaging)
            })
        // Сетка в метрах сама является товаром. Для покупок и производства сохраняем прежние ограничения.
        val sale = parsed as? ParsedCommand.AddSale
        val packageProblem = if (sale == null) {
            words.any { IntentWords.startsWithAny(it, packaging) }
        } else {
            words.any { it.isSalePackage() && !(sale.suffix == Suffix.METERS && it in netForms) } &&
                (!measuredBatch || sale.title?.let(::normalizeRu)?.isSalePackage() == true ||
                    sale.pricePerUnit != null && sale.issue == null && !values.verifiedSalePair(sale))
        }
        if ((basicTrial || packageCount) && (words.any { it in pairs } || packageProblem)) {
            // Штатное уточнение сохраняет выбор из справочника и не предлагает запись.
            if (!basicTrial && parsed is ParsedCommand.AddSale && parsed.missingSlot() == MissingSlot.UNIT &&
                parsed.productChoices.isNotEmpty()) return parsed
            return ParsedCommand.Clarify("unit", "unknown_package_size",
                "Уточните общее количество товара без упаковки и повторите команду с единицей измерения.")
        }
    }
    if (!basicTrial && (prior.write != null || parsed == ParsedCommand.Confirm)) return parsed
    if (parsed == ParsedCommand.Confirm) {
        val draft = prior.write ?: return ParsedCommand.Help
        // Основной NLU считает одинаковые разобранные команды повтором. Исходная реплика
        // при этом может содержать вопрос, другую ферму или приблизительное количество.
        if ('?' in text || fields.size != tokens.size || words.isEmpty() || words.any { it !in IntentWords.CONFIRM } &&
            words.joinToString(" ") !in repeatPhrases) return ParsedCommand.Help
        return draft.basicProblem(ctx) ?: parsed
    }
    if (parsed !is ParsedCommand.Write) return parsed

    fun has(vararg prefixes: String) = words.any { w -> prefixes.any(w::startsWith) }
    // Короткое число с единицей само по себе бывает частью вопроса, плана или перевода денег.
    if ('?' in text || words.any { it in setOf("ли", "нужно", "нужны", "хочу", "хотим", "собираемся") } ||
        has("планир", "собираюсь", "намерен", "буду", "соберусь") ||
        prior.write == null && "нет" in words) return ParsedCommand.Help

    val purchase = words.withIndex().any { (i, word) ->
        val label = if (words.getOrNull(i - 1) == "всей") i - 2 else i - 1
        IntentWords.startsWithAny(word, purchaseWords) &&
            !(word == "покупки" && words.getOrNull(label) in purchaseTotals)
    }
    if (parsed is ParsedCommand.AddExpense && purchase && parsed.count != null &&
        parsed.pricePerUnit == null && words.unclearPurchaseCost()) {
        return ParsedCommand.Clarify("price_basis", "ambiguous_cost",
            "Это цена за единицу или сумма за всё? Повторите команду с уточнением.")
    }
    // Расход без складской позиции допускает одну общую сумму, в том числе за услугу.
    if (!basicTrial && parsed is ParsedCommand.AddExpense &&
        (!purchase || ctx.productTitles.none { it.title == parsed.title })) return parsed
    val recordAmount = parsed is ParsedCommand.AddProduction &&
        words.zipWithNext().any { (verb, word) -> IntentWords.startsWithAny(verb, entryWords) && word == "сколько" }
    if (has("скольк") && !recordAmount ||
        has("покаж", "посчитай", "рассчитай", "хватит", "перечисл", "перевод",
            "заплатить", "продам", "куплю", "заказал", "обмен", "подар", "отмен", "отчет", "напомн",
            "разби", "съел", "раздал", "израсход", "скорм", "разлил", "оставил",
            "выброс", "испорт", "пропал", "порча", "утрат", "потрат", "списа", "спиш",
            "съед", "употреб", "сгнил", "недостач", "пролил", "утек", "украл", "вычти", "уменьш",
            "убыл", "выбыл", "выбыти", "потер", "ожида", "предстои", "собрался", "заказан",
            "кредит", "рассроч", "аванс", "предоплат", "задат", "долг", "отсроч")) {
        return ParsedCommand.Help
    }
    if (words.namesOtherProject()) return ParsedCommand.Unsupported("Записи доступны только в текущем хозяйстве.")
    if (parsed is ParsedCommand.AddProduction) {
        if (fields.originHint() == ProductOrigin.EXPENSES)
            return ParsedCommand.Clarify("origin", "purchased_product",
                "Уточните действие. Покупной товар нельзя записать как собственную продукцию.")
        if (has("использова", "направил", "направлен", "вычерк", "выдал", "отнес", "отдал", "передал",
                "отвез", "продать", "остаток", "отдан", "выдан", "выброш", "вычтен", "передан",
                "испорчен", "утрачен", "израсходован", "уничтожен", "план") ||
            words.zipWithNext().any { (a, b) -> a == "на" && b in setOf("производство", "корм") })
            return ParsedCommand.Help
    }

    val production = has("продукци") || IntentWords.hasProductionAction(fields)
    val sale = IntentWords.hasSaleAction(words)
    if (sale && parsed !is ParsedCommand.AddSale || purchase && parsed !is ParsedCommand.AddExpense ||
        production && parsed !is ParsedCommand.AddProduction || "или" in words || "либо" in words ||
        parsed is ParsedCommand.AddProduction && ("по" in words && fields.count { it.isNumber } > 1 ||
            words.any(Units::isCurrencyWord)) || words.hasSeveralProducts(ctx, measuredBatch, parsed is ParsedCommand.AddSale)) {
        return ParsedCommand.Clarify("action", "multiple_or_conflicting_actions",
            "Уточните действие и назовите один товар за раз.")
    }
    // «5 яблок» не означает «5 кг яблок». Яйца поштучно можно назвать без «шт.».
    if (parsed.measuredAmount() && prior.write?.measuredAmount() != true &&
        values.quantityUnit(sale = parsed is ParsedCommand.AddSale) == null) {
        return ParsedCommand.Clarify("unit", "quantity_unit_required",
            "Уточните единицу измерения и повторите команду с количеством.")
    }
    if (parsed.issue?.code == "conflicting_unit_and_total_price") return parsed
    if (values.hasSurplusNumbers(parsed)) return uncertainAmount()
    val proposedTitle = when (parsed) {
        is ParsedCommand.AddProduction -> parsed.title.takeUnless { parsed.titleResolved }
        is ParsedCommand.AddSale -> parsed.title.takeUnless { parsed.titleResolved }
        else -> null
    }
    if (proposedTitle != null && proposedTitle.unclearTitle(text))
        return ParsedCommand.Clarify("title", "unknown_product", "Уточните название товара и повторите команду.")
    if (parsed is ParsedCommand.AddProduction && parsed.missingSlot() == null &&
        !values.describesReceipt(parsed)) return ParsedCommand.Help
    if (parsed is ParsedCommand.AddSale && prior.write == null && !sale &&
        !has("продай", "продаю", "сдал", "отгруз", "выручил", "покупател", "клиент", "заказчик"))
        return ParsedCommand.Help
    if (parsed is ParsedCommand.AddExpense && !purchase && prior.write !is ParsedCommand.AddExpense)
        return ParsedCommand.Help
    return if (basicTrial || parsed is ParsedCommand.AddExpense) parsed.basicProblem(ctx) ?: parsed else parsed
}

private val purchaseWords = listOf("купил", "купить", "приобре", "покупк", "закуп")
private val purchaseTotals = setOf("сумма", "сумму", "суммой", "стоимость", "итог")

/** После разбора ставки слово «за» само по себе не доказывает итог: оно может относиться к дате. */
private fun List<String>.unclearPurchaseCost(): Boolean {
    val cost = indexOfFirst { it.startsWith("стоимост") || it == "стоит" }
    if (cost < 0 || getOrNull(cost - 1)?.startsWith("общ") == true) return false
    return none { it == "итого" || it == "всего" } &&
        zipWithNext().none { (a, b) -> a == "за" && b in setOf("все", "всю", "партию") }
}

private val unknownProducts = setOf("что-то", "чего-то", "что-нибудь", "чего-нибудь", "неизвестно")
private val measurementWords = setOf("вес", "весом", "масса", "массой", "объем", "объемом", "количество",
    "количеством", "партия", "партию", "партии", "выпуск", "выпуска", "составил", "составила", "составило")

private fun String.unclearTitle(text: String): Boolean {
    val name = normalizeRu(this)
    if (name in unknownProducts) return true
    val command = normalizeRu(text)
    if ("«$name»" in command || "\"$name\"" in command) return false
    return name.split(' ').any { it in unknownProducts || it in measurementWords }
}

private val farmWords = setOf("ферма", "ферме", "ферму", "фермы", "хозяйстве", "хозяйство", "хозяйства")
private val currentProject = setOf("своей", "своем", "этом", "этой", "текущем", "текущей", "активном", "нашей", "нашем")
private val packaging = listOf("ящик", "короб", "мешок", "мешк", "корзин", "ведр", "бутыл", "банк", "банок",
    "пачк", "пакет", "лоток", "лотк", "упаков", "тюк", "канистр", "бочк", "бочек", "поддон", "контейнер",
    "кассет", "упак", "связк", "бидон", "рулон", "пучок", "пучк")
private val pairs = setOf("пара", "пару", "пары", "пар")

private val netForms = setOf("сетка", "сетки", "сетку", "сетке", "сеткой", "сеток", "сеткам", "сетками", "сетках")

// Сопоставляем целые слова: «бак» не должен захватить баклажаны, «банка» — банковскую услугу.
private val salePackages = buildSet {
    fun forms(vararg stems: String, endings: String) {
        for (stem in stems) for (ending in endings.split('|')) add(stem + ending)
    }
    addAll(netForms)
    forms("бидон", "контейнер", "поддон", "рулон", "пакет", "баллон", "флакон", "резервуар",
        "кузов", "прицеп", "вагон", "бокс", "стакан", "чан", "термос", "еврокуб",
        "кувшин", "жбан", "бункер", "воз", "поднос", "блистер", "коррекс",
        endings = "|а|у|ом|е|ы|ов|ам|ами|ах")
    forms("ящик", "тюк", "бак", "пакетик", "стаканчик", "бидончик", "контейнерчик", "бурдюк",
        "кувшинчик", "жбанчик", "кег", "гофроящик", "поддончик",
        endings = "|а|у|ом|е|и|ов|ам|ами|ах")
    forms("ящичек", "кулек", "бочонок", "мешок", "мешочек", "лоток", "лоточек", "пучок", "бутылек",
        "сундучок", "коробок", "горшок", "горшочек", "гофролоток", "яйцелоток", "тючок", endings = "")
    forms("ящичк", "кульк", "бочонк", "мешк", "мешочк", "лотк", "лоточк", "пучк", "сундучк", "бутыльк",
        "горшк", "горшочк", "гофролотк", "яйцелотк", "тючк",
        endings = "а|у|ом|е|и|ов|ам|ами|ах")
    forms("короб", endings = "|а|у|ом|е|ов|ам|ами|ах")
    forms("кул", endings = "ь|я|ю|ем|е|и|ей|ям|ями|ях")
    forms("бад", endings = "ья|ьи|ью|ьей|ей|ьям|ьями|ьях")
    forms("бутыл", endings = "ь|и|ю|ью|ей|ям|ями|ях")
    forms("емкост", endings = "ь|и|ью|ей|ям|ями|ях")
    forms("корзин", "канистр", "кассет", "цистерн", "палет", "паллет", "машин", "фур", "ванн", "торб",
        endings = "а|ы|у|е|ой||ам|ами|ах")
    forms("фляг", "фляжк", "бочк", "кадк", "кадушк", "бутылк", "бутылочк", "баклажк",
        "банк", "баночк", "коробк", "коробочк", "пачк", "пачечк", "упаковк", "связк",
        "корзинк", "сеточк", "сумк", "авоськ", "кружк", "сумочк", "кринк", "крынк",
        "телег", "тележк", "тачк", "плетенк", "корзиночк", "подложк", "ячейк", "кассетк",
        endings = "а|и|у|е|ой|ам|ами|ах")
    forms("фляг", "фляжек", "бочек", "кадок", "кадушек", "бутылок", "бутылочек", "баклажек",
        "банок", "баночек", "коробочек", "пачек", "пачечек", "упаковок", "связок",
        "корзинок", "сеточек", "сумок", "авосек", "кружек", "сумочек", "кринок", "крынок",
        "телег", "тележек", "тачек", "плетенок", "корзиночек", "подложек", "ячеек", "кассеток",
        "ведер", "ведерок", "ведерец", "кегой", "упак", endings = "")
    forms("ведр", "ведерк", "ведерц", "лукошк", endings = "о|а|у|ом|е|ам|ами|ах")
    add("лукошек")
}

internal fun String.isSalePackage() = this in salePackages

/** Упаковка называет всю партию, а не единицу количества или ставку за одну упаковку. */
internal fun List<Token>.measuredSaleBatch(ctx: NluContext, packageIndex: Int? = null): Boolean {
    val pack = indices.singleOrNull { this[it].text.isSalePackage() } ?: return false
    if (packageIndex != null && packageIndex != pack) return false
    if (separatePackageAt(pack)) return false
    fun word(i: Int) = getOrNull(i)?.text
    val marker = saleGroupMarker(pack)
    val whole = marker != null && word(marker - 1) == "за" ||
        word(pack - 1) == "все" && word(pack + 1) == "вместе" ||
        word(pack - 1) == "за" && word(pack - 2) in setOf("всего", "итого")
    val container = if (word(pack - 1) in setOf("нашего", "нашей", "одной", "одного")) pack - 2 else pack - 1
    val contents = word(container) in setOf("в", "из") &&
        word(container - 1) in setOf("объем", "партию", "вес", "массу") &&
        word(container - 2) in setOf("весь", "всю")
    if (!whole && !contents) return false
    return indices.count { i ->
        val next = word(i + 1) ?: return@count false
        if (!this[i].isNumber || saleRateOne(i) || i + 1 == pack) return@count false
        val unit = Units.unit(next, true)?.suffix
        if (unit != null) return@count unit in measuredUnits || unit == Suffix.PIECES
        val name = Lexicon.product(next)?.lemma ?: next
        val choices = ctx.productTitles.filter { EntityResolver.wordScore(name, it.title) >= 0.9 }
        choices.map { it.title }.distinct().size == 1 && choices.all { it.suffix == Suffix.PIECES }
    } == 1
}

private val measuredUnits = setOf(Suffix.KILOGRAM, Suffix.GRAM, Suffix.TONS, Suffix.LITERS, Suffix.MILLILITRES)
private val repeatPhrases = setOf("повтори карточку", "оставь первую карточку", "оставь прежнюю карточку",
    "верни карточку", "оставь карточку", "оставь первую", "покажи карточку")
private val uncertainValue = Regex("""\d\s*[-–—]\s*\d|[~≈≃<>≤≥±+]|\d+\s*(?:или|либо)\s*\d+""")
private val estimates = setOf("примерно", "около", "приблизительно", "почти", "порядка", "где-то",
    "больше", "более", "меньше", "менее", "свыше", "минимум", "максимум", "лишним", "ориентировочно")
private val bounds = setOf("от", "до")
private fun uncertainAmount() = ParsedCommand.Clarify("count", "uncertain_amount",
    "Повторите команду с точными значениями без диапазонов и приблизительных сумм.")

private val noteMarker = Regex("""(?<![\p{L}\p{N}_])(?:${StopWords.NOTE_MARKERS.joinToString("|")})""", RegexOption.IGNORE_CASE)
private fun String.substringBeforeNote() = noteMarker.find(this)?.let { take(it.range.first) } ?: this

private fun List<Token>.hasEstimate(text: String): Boolean =
    uncertainValue.containsMatchIn(text) || any { it.isNumber } && (any { it.text in estimates } ||
        zipWithNext().any { (prefix, amount) ->
            prefix.text == "от" && amount.text == "силы" || prefix.text in bounds && amount.isNumber
        } || any { it.text == "до" } && any { it.text == "от" })

private val entryWords = listOf("добав", "занес", "запиш", "запис", "внес", "учт", "учет", "зафикс",
    "отметь", "оформи", "зарегистрируй", "впиши")
private val productionWords = (IntentWords.PRODUCTION - entryWords) + (IntentWords.PRODUCTION_LABELS - "продукци") + listOf(
    "поступлен", "поступил", "выпустил", "приход", "выход", "вышло", "вышел", "изготов", "заготов",
    "сделал", "снял", "набрал", "нарвал", "выкопал", "сварил", "испеч", "испек",
    "намолот", "сорвал", "накачал", "откачал", "прибавилось", "приготов", "принял", "насчитал",
    "созрел", "вызрел", "отжал", "выжал", "срезал", "намолол", "выловил"
)
private val receiptPeriods = setOf("утро", "вечер", "день", "смену", "сутки", "ночь", "сегодня", "вчера")
private val nominalWords = receiptPeriods + measurementWords + setOf(
    "количестве", "я", "мы", "это", "пожалуйста", "как", "журнал", "итого", "всего", "ровно",
    "утром", "вечером", "итогам", "дня", "готово", "уже", "участка", "огорода", "сада", "грядок", "нашей")
private val receiptPrepositions = setOf("в", "во", "на", "за", "по", "от", "у", "с", "со", "из", "к", "ко", "при", "после")
private val adjective = Regex("""[а-я]{2,}(?:ый|ий|ая|яя|ое|ее|ые|ие|ую|юю|ого|его|ых|их|ым|им|ыми|ими)""")
private val batchResult = Regex("""(?:взвешен|измерен|подсчитан|отобран|перебран|отсортирован|подготовлен|очищен|готов)(?:а|о|ы)?""")

private fun ParsedCommand.Write.measuredAmount(): Boolean = when (this) {
    is ParsedCommand.AddProduction -> count != null && suffix != null && suffix != Suffix.PIECES
    is ParsedCommand.AddSale -> count != null && suffix != null && suffix != Suffix.PIECES
    is ParsedCommand.AddExpense -> count != null && suffix != null && suffix != Suffix.PIECES
    is ParsedCommand.AddAnimal -> false
}

private fun List<String>.namesOtherProject() = withIndex().any { (i, word) ->
    val previous = getOrNull(i - 1)
    val localReceipt = word in farmWords && previous in setOf("на", "в") &&
        (getOrNull(i - 3) == "у" && getOrNull(i - 2) == "себя" ||
        getOrNull(i + 1)?.let { next ->
            IntentWords.startsWithAny(next, productionWords) ||
                next == "за" && getOrNull(i + 2) in receiptPeriods &&
                getOrNull(i + 3)?.let { IntentWords.startsWithAny(it, productionWords) } == true
        } == true)
    (word.startsWith("проект") || word in farmWords) && previous !in currentProject && !localReceipt
}

/** Для именной группы проверяем связь слов с товаром. Просьба о записи может стоять с любой стороны. */
private fun List<Token>.describesReceipt(entry: ParsedCommand.AddProduction): Boolean {
    if (IntentWords.hasProductionAction(this) || any { IntentWords.startsWithAny(it.text, productionWords) }) return true
    val name = entry.title?.let(::normalizeRu) ?: return false
    val parts = name.split(' ')
    fun product(word: String) = parts.any { EntityResolver.wordScore(word, it) >= 0.9 } ||
        Lexicon.product(word)?.lemma?.let(::normalizeRu) == name
    val record = entry.titleResolved && any { IntentWords.startsWithAny(it.text, entryWords) }
    // Взвешивание само по себе не означает поступление. Требуется явная просьба о записи.
    if (record && any { batchResult.matches(it.text) }) return true
    return indices.all { i ->
        val word = this[i].text
        val next = getOrNull(i + 1)?.text
        this[i].isNumber || Units.isUnitWord(word) || word in nominalWords || product(word) ||
            word.startsWith("продукци") || IntentWords.startsWithAny(word, entryWords) ||
            word in receiptPrepositions ||
            entry.titleResolved && next != null && adjective.matches(word) &&
                (product(next) || next in nominalWords || next.startsWith("продукци"))
    }
}

/** Допустимы составное количество и проверенная пара «ставка + итог». Дату уже исключили. */
private fun List<Token>.hasSurplusNumbers(command: ParsedCommand.Write): Boolean {
    val numbers = indices.count { i -> this[i].isNumber && (command !is ParsedCommand.AddSale || !saleRateOne(i)) }
    val count = numbers - if (mixedQuantity() != null) 1 else 0
    if (command is ParsedCommand.AddProduction) return count > 1
    if (count < 3) return false
    if (command is ParsedCommand.AddSale) return count != 3 || !verifiedSalePair(command)
    val explicitTotal = any { it.text in setOf("итого", "всего", "итог", "сумма", "сумму") }
    val explicitRate = any { it.text == "по" } ||
        zipWithNext().any { (a, b) -> a.text == "за" && Units.isUnitWord(b.text) }
    return count > 3 || !explicitTotal || !explicitRate
}

private fun List<String>.hasSeveralProducts(ctx: NluContext, measuredBatch: Boolean, sale: Boolean): Boolean {
    val names = ctx.productTitles.map { normalizeRu(it.title) }.distinct()
    val mentioned = mapIndexedNotNull { i, word ->
        if (word.length < 3 || StopWords.isStop(word) || Units.isUnitWord(word) || Units.isCurrencyWord(word) ||
            word == "тары" && getOrNull(i - 1) == "без" ||
            sale && word.startsWith("доставк") && getOrNull(i - 1) in setOf("с", "без", "после", "до") ||
            measuredBatch && word.isSalePackage())
            return@mapIndexedNotNull null
        names.firstOrNull { it == word } ?: Lexicon.product(word)?.lemma?.let(::normalizeRu)
            ?: names.singleOrNull { ' ' !in it && EntityResolver.wordScore(word, it) >= 0.9 }
    }.distinct()
    return mentioned.size > 1 && mentioned.none { full -> mentioned.all { part -> full.contains(part) } }
}

internal fun ParsedCommand.Write.basicProblem(ctx: NluContext): ParsedCommand.Clarify? {
    fun ask(field: String, prompt: String) = ParsedCommand.Clarify(field, "basic_missing_$field", prompt)
    fun product() = ask("title", "Уточните название товара и повторите команду.")
    return when (this) {
        is ParsedCommand.AddAnimal -> ask("action", "Добавление животных доступно в режиме «Все команды».")
        is ParsedCommand.AddProduction -> if (title != null && !titleResolved) product() else null
        is ParsedCommand.AddSale -> when {
            missingSlot() != null -> null
            buyer != null && buyer !in ctx.buyers -> ask("buyer", "Уточните покупателя из справочника.")
            productOrigin == null || ctx.productTitles.none {
                it.title == title && it.suffix == suffix && it.origin == productOrigin
            } -> ask("origin", "Уточните товар из справочника и его происхождение. Свой или покупной?")
            else -> null
        }
        is ParsedCommand.AddExpense -> when {
            title != null && !titleResolved -> product()
            missingSlot() != null -> null
            count == null || suffix == null -> ask("count", "Укажите количество и единицу покупки в команде.")
            category.isNullOrBlank() -> ask("category", "Уточните категорию покупки и повторите команду с ней.")
            else -> null
        }
    }
}

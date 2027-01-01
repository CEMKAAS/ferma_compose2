package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate

/** Служебные слова, которые не могут быть названием продукта/именем. */
internal object StopWords {
    val PREPOSITIONS = setOf(
        "в", "во", "на", "за", "по", "от", "у", "с", "со", "из", "для", "к", "ко", "о", "об", "обо", "про", "при", "до", "без",
        "под", "над", "через", "около", "после", "перед", "между", "из-за"
    )
    val FILLERS = setOf(
        "я", "мы", "он", "она", "они", "мне", "нам", "меня", "тебя", "нас", "вас", "них", "его", "её", "ее", "ему", "ей", "ним", "ней",
        "мой", "моя", "мои", "моё", "мое", "это", "этот", "эту", "эти", "ещё", "еще",
        "тоже", "также", "пожалуйста", "давай", "надо", "нужно", "хочу", "хотел", "хотела", "можно", "вот", "ну", "так", "типа",
        "значит", "короче", "то", "что", "чтобы", "бы", "же", "ли", "и", "а", "но", "или", "все", "всё", "всего", "итого", "там",
        "тут", "здесь", "уже", "просто", "вроде", "примерно", "где-то", "около", "сейчас", "теперь", "потом", "затем", "снова",
        "опять", "ещё", "общем", "общей", "общая", "общий", "сумма", "сумму", "суммой", "сумме", "цена", "цену", "ценой", "цене",
        "стоимость", "стоимостью", "стоимости", "количество", "количестве", "количеством", "кол-во", "штук", "рублей", "деньги",
        "денег", "запись", "записи", "продукцию", "продукции", "продукция", "продукт", "продукта", "товар", "товара", "товары",
        "расход", "расходы", "покупку", "покупка", "продажу", "продажа", "продажи", "животное", "животного", "животных", "себе",
        "наш", "наша", "наше", "наши", "свой", "своя", "свои", "свою", "сегодняшний", "новый", "новую", "новое", "нового", "новая",
        "одного", "одну", "один", "одна", "одно", "каждый", "каждая", "лишь", "только", "именно", "ровно", "почти", "как", "будто",
        "кг", "л", "шт", "год", "месяц", "неделя", "день", "дня", "дней", "назад",
        "своего", "своих", "собственного", "покупного", "купленного", "поштучно", "журнал",
        "хозяйстве", "всем", "видам", "всех", "товаров", "самца", "самку", "самец", "самок", "самка", "самки",
        "отметь", "оформи", "какие", "были", "видеть", "какая", "была", "было", "поголовье", "кличка", "кличке",
        "зарегистрируй", "карточку", "добавление", "внесение", "группу", "группа", "заведи",
        "укажи", "впиши", "название", "наименование", "чеку", "накладной", "графе", "колонке", "цены"
    )
    val ANIMAL_PREPOSITIONS = setOf("от", "у", "с", "со")
    val NOTE_MARKERS = listOf("примечани", "заметк", "коммент", "пометк")
    val CATEGORY_MARKERS = listOf("категори")
    val BUYER_MARKERS = listOf("покупател", "клиент", "заказчик")
    val FOR = setOf("для")

    fun isVerbLike(word: String): Boolean =
        IntentWords.startsWithAny(word, IntentWords.PRODUCTION) ||
                IntentWords.startsWithAny(word, IntentWords.SALE) ||
                IntentWords.startsWithAny(word, IntentWords.EXPENSE) ||
                IntentWords.startsWithAny(word, IntentWords.ANALYSIS_STRONG) ||
                IntentWords.startsWithAny(word, IntentWords.ANALYSIS_NOUNS) ||
                word.startsWith("родил") || word.startsWith("появил") || word.startsWith("завел") ||
                word.startsWith("помощ") || word.startsWith("умееш")

    fun isStop(word: String): Boolean = word in PREPOSITIONS || word in FILLERS || isVerbLike(word)
}

/** Единственное составное количество вида «два литра и восемьсот миллилитров». */
internal fun List<Token>.mixedQuantity(): Pair<Double, Suffix>? {
    val i = indices.singleOrNull { index ->
        this[index].isNumber && getOrNull(index + 2)?.text == "и" &&
            getOrNull(index + 3)?.isNumber == true && index + 4 < size
    } ?: return null
    val major = this[i].number ?: return null
    val minor = this[i + 3].number ?: return null
    if (major <= 0 || major % 1.0 != 0.0 || minor <= 0 || minor >= 1000 || minor % 1.0 != 0.0) return null
    val unit = Units.unit(this[i + 1].text, true)?.suffix ?: return null
    val subunit = Units.unit(this[i + 4].text, true)?.suffix ?: return null
    if (!(unit == Suffix.LITERS && subunit == Suffix.MILLILITRES ||
            unit == Suffix.KILOGRAM && subunit == Suffix.GRAM)) return null
    val exact = major.toBigDecimal() + minor.toBigDecimal().movePointLeft(3)
    val value = exact.toDouble()
    if (!value.isFinite() || value.toBigDecimal().compareTo(exact) != 0) return null
    return value to unit
}

/** Извлечение слотов из токенов для заданного интента. */
class SlotExtractor(
    tokens: List<Token>,
    private val ctx: NluContext,
    private val source: String? = null
) {
    // Дата, суммы и имена внутри примечания не относятся к самой операции.
    private val noteIndex = tokens.indexOfFirst { token -> StopWords.NOTE_MARKERS.any { token.text.startsWith(it) } }
    private val note = if (noteIndex >= 0 && noteIndex < tokens.lastIndex)
        tokens.drop(noteIndex + 1).joinToString(" ") { it.text } else null
    private val tokens = if (noteIndex < 0) tokens else tokens.take(noteIndex)
    private val texts = this.tokens.map { it.text }
    private val used = mutableSetOf<Int>()
    private val declaredUnit = this.tokens.declaredUnitIndex()?.let { index ->
        // «Единица измерения — литр» задаёт единицу, но не количество.
        used += index
        if (texts[index - 1] == "измерения") used += index - 1
        Units.unit(texts[index], true)?.suffix
    }
    private var animalChoices: List<KnownAnimal>? = null
    private var buyerChoices = emptyList<String>()
    private var conflictingPrices = false

    private data class Money(
        val perUnit: Double?, val total: Double?, val rateUnit: Suffix?, val needsBasis: Boolean
    )

    private val grouped = texts.any { word -> Units.unit(word, true)?.let { it.multiplier != 1.0 } == true }

    // В количестве уже будут штуки. До ответа сохраняем, что в запросе были десятки или дюжины.
    private fun priceIssue(money: Money? = null, count: Double? = null, total: Double? = null): SlotIssue? = when {
        conflictingPrices -> SlotIssue(MissingSlot.PRICE, "conflicting_unit_and_total_price")
        grouped && count != null && (money == null || money.needsBasis) -> SlotIssue(
            if (money == null && total == null) MissingSlot.PRICE else MissingSlot.PRICE_BASIS,
            GROUP_PRICE
        )
        else -> null
    }

    // ---------- Публичные разборы ----------

    fun production(): ParsedCommand.AddProduction {
        val date = date()
        val animal = animal()
        val quantity = quantity()
        val count = quantity?.first ?: looseNumber()
        val title = namedItem(TitleScope.PRODUCTION) { title(TitleScope.PRODUCTION) ?: impliedProduct(animal) }
        return ParsedCommand.AddProduction(
            title = title?.title,
            count = count,
            suffix = quantity?.second ?: declaredUnit ?: title?.suffix,
            date = date,
            animal = animal,
            animalChoices = animalChoices,
            note = note,
            titleResolved = title?.resolved == true
        )
    }

    fun sale(): ParsedCommand.AddSale {
        val date = date()
        val money = money(sale = true)
        val quantity = quantity(sale = true)
        val buyer = buyer()
        var count = quantity?.first
        var total = money?.total
        val perUnit = money?.perUnit
        if (count == null) {
            val loose = looseNumbers()
            when {
                money != null && loose.isNotEmpty() -> count = loose[0]
                loose.size >= 2 -> { count = loose[0]; total = loose[1] }
                loose.size == 1 -> count = loose[0]
            }
        } else if (money == null) {
            looseNumbers().firstOrNull()?.let { total = it }
        }
        val title = title(TitleScope.SALE)
        return ParsedCommand.AddSale(
            title = title?.title,
            count = count,
            suffix = quantity?.second ?: declaredUnit ?: title?.suffix ?: money?.rateUnit,
            pricePerUnit = perUnit.takeUnless { conflictingPrices },
            priceTotal = total.takeUnless { conflictingPrices },
            buyerChoices = buyerChoices,
            needsPriceBasis = money?.needsBasis == true || money == null && total != null,
            issue = priceIssue(money, count, total),
            buyer = buyer,
            date = date,
            note = note,
            titleResolved = title?.resolved == true,
            productOrigin = title?.origin
        )
    }

    fun expense(): ParsedCommand.AddExpense {
        val date = date()
        val money = money()
        val quantity = quantity()
        val explicitCategory = explicitCategory()
        var count = quantity?.first
        var total = money?.total
        val perUnit = money?.perUnit
        val looseIdx = looseNumberIndices()
        val loose = looseIdx.map { tokens[it].number!! }
        if (count == null) {
            when {
                money != null && loose.isNotEmpty() -> count = loose[0]
                loose.size >= 2 -> { count = loose[0]; total = loose[1] }
                // «купил 2 мешка комбикорма» — число перед существительным это количество, а не сумма
                loose.size == 1 -> if (numberBeforeNoun(looseIdx[0])) count = loose[0] else total = loose[0]
            }
        } else if (money == null && loose.isNotEmpty()) total = loose[0]
        val title = namedItem(TitleScope.EXPENSE) { serviceTitle() ?: title(TitleScope.EXPENSE) }
        val category = explicitCategory
            ?: title?.lexicon?.expenseCategory
            ?: Lexicon.expenseCategory(texts)
            ?: knownCategory()
        // Разовая услуга ветеринара в старой форме учитывается в штуках.
        val service = title?.lexicon?.lemma == "Ветеринар" && perUnit == null
        val suffix = quantity?.second ?: declaredUnit ?: money?.rateUnit ?: title?.suffix
        return ParsedCommand.AddExpense(
            title = title?.title,
            count = count ?: 1.0.takeIf { service },
            suffix = suffix.takeIf { count != null || perUnit != null || service || declaredUnit != null },
            needsPriceBasis = money?.needsBasis == true && (count != null || perUnit != null) ||
                money == null && total != null && count != null,
            issue = priceIssue(money, count, total) ?: if (declaredUnit != null && count == null && !service)
                SlotIssue(MissingSlot.COUNT, "missing_quantity") else null,
            pricePerUnit = perUnit.takeUnless { conflictingPrices },
            priceTotal = total.takeUnless { conflictingPrices },
            category = category,
            date = date,
            note = note,
            titleResolved = title?.resolved == true
        )
    }

    fun animal(intentHasPurchase: Boolean): ParsedCommand.AddAnimal {
        val date = date()
        val money = money(animal = true)
        var species: SpeciesMatch? = null
        texts.forEachIndexed { i, w ->
            if (species == null && i !in used) Lexicon.species(w)?.let { species = it; used += i }
        }
        val quantity = quantity()
        // «Одной группой» описывает способ регистрации, а не ещё одно животное.
        texts.indices.filterTo(used) { i ->
            texts[i] == "одной" && texts.getOrNull(i + 1) == "группой"
        }
        val looseIdx = looseNumberIndices()
        val loose = looseIdx.map { tokens[it].number!! }
        // Сохраняем старую запись «купил 20 кур 5000» и «купил корову 50000».
        // Число перед названием вида никогда не является ценой.
        val speciesIndex = texts.indexOfFirst(Lexicon::isSpeciesWord)
        val trailingPrice = intentHasPurchase && money == null && speciesIndex >= 0 &&
            looseIdx.lastOrNull() == tokens.lastIndex && tokens.lastIndex == speciesIndex + 1 &&
            (loose.size == 2 || quantity != null || texts[speciesIndex] in setOf("корову", "козу", "овцу", "курицу", "свинью"))
        val quantities = if (trailingPrice) loose.dropLast(1) else loose
        val heads = quantity?.first ?: quantities.firstOrNull() ?: 1.0
        // Ноль оставляет поле незаполненным, дробь или переполнение не округляем до целого стада.
        val count = heads.toInt().takeIf { it > 0 && it.toDouble() == heads } ?: 0
        val isGroup = count > 1
        val match = species
        val marker = texts.indexOfFirst { it.startsWith("кличк") || it == "имени" }
        val rawName = if (marker >= 0) texts.drop(marker + 1).firstOrNull { it != "на" && it in remainingWords() }
            else remainingWords().firstOrNull { it.length >= 2 }
        val name = when {
            isGroup -> null
            rawName != null -> Lexicon.animalNameNominative(rawName)
            else -> null
        }
        val sex = when {
            texts.any { it in setOf("самец", "самца", "самцы") } -> true
            texts.any { it in setOf("самка", "самку", "самки", "самок") } -> false
            else -> match?.sex
        }
        val type = when {
            match == null -> remainingWords().getOrNull(if (rawName != null) 1 else 0)?.capitalizeRu()
            match.displayType != null -> if (isGroup && !match.isYoung) match.species.groupName else match.displayType
            isGroup -> match.species.groupName
            sex != null -> match.species.nameFor(sex)
            else -> match.species.commonName
        }
        val rate = money?.perUnit
        val price = rate?.times(count) ?: money?.total ?: loose.lastOrNull()?.takeIf { trailingPrice }
        if (rate != null && money.total != null && price != money.total) conflictingPrices = true
        val ambiguousCount = quantities.size > (if (quantity == null) 1 else 0) ||
            quantity != null && quantity.second !in setOf(Suffix.HEADS, Suffix.PIECES) ||
            intentHasPurchase && !trailingPrice && looseIdx.singleOrNull()?.let { index ->
                index > speciesIndex && texts.none { it.startsWith("поголов") }
            } == true
        return ParsedCommand.AddAnimal(
            name = name,
            type = type,
            species = match?.species ?: AnimalSpecies.UNKNOWN,
            sex = sex,
            count = if (ambiguousCount) 0 else count,
            date = date,
            priceTotal = price.takeUnless { conflictingPrices },
            purchaseRate = rate.takeUnless { conflictingPrices },
            issue = priceIssue(),
            note = note
        )
    }

    fun analysis(): ParsedCommand.Analysis {
        val period = RuDates.extractPeriod(tokens, ctx.today)
        period?.used?.let { used += it }
        var speciesMatch: SpeciesMatch? = null
        texts.forEachIndexed { i, w -> if (speciesMatch == null) Lexicon.species(w)?.let { speciesMatch = it; used += i } }

        val has = { prefixes: List<String> -> texts.any { w -> prefixes.any { w.startsWith(it) } } }
        val stock = has(listOf("остат", "осталос", "склад", "запас", "наличи", "хранит"))
        val finance = has(listOf("выручк", "доход", "заработ", "прибыл", "убыт", "баланс", "финанс", "денег", "деньги", "касс"))
        val expenses = has(listOf("расход", "потрат", "затрат", "трат", "купил", "покупк", "потрач"))
        val sales = has(listOf("прода", "реализ", "сдал", "выручил"))
        val headcount = has(listOf("поголов", "численност"))
        val animals = headcount || speciesMatch != null || has(listOf("животн", "скот", "стад", "птиц"))
        val production = has(listOf("производств", "произвед", "надой", "надои")) || "выход" in texts
        val summary = has(listOf("анализ", "статистик", "отчет", "сводк", "итог", "динамик", "покаж"))

        // Слова запроса и область отчёта не должны становиться названием товара.
        val framing = setOf("какой", "какое", "каков", "какова", "выход", "объем", "дай", "назови", "нужен",
            "нужна", "узнать", "сверить", "подведи", "хозяйство", "хозяйству", "целом", "весь", "включительно",
            "другой", "вопрос", "обошлось", "журналу", "журнала")
        texts.indices.filterTo(used) { texts[it] in framing }
        val title = title(TitleScope.ANY)
        val product = title?.title?.takeUnless { headcount }
        val kind = when {
            stock -> AnalysisKind.STOCK
            animals && product == null -> AnalysisKind.ANIMALS
            sales -> AnalysisKind.SALES
            expenses -> AnalysisKind.EXPENSES
            finance && product != null -> AnalysisKind.SALES
            finance -> AnalysisKind.FINANCE
            production -> AnalysisKind.PRODUCTION
            summary && product != null -> AnalysisKind.PRODUCT_SUMMARY
            summary -> AnalysisKind.FINANCE
            else -> AnalysisKind.PRODUCTION
        }
        return ParsedCommand.Analysis(
            kind = kind,
            product = product,
            period = period?.value ?: Period.currentMonth(ctx.today),
            species = speciesMatch?.species,
            periodExplicit = period != null
        )
    }

    // ---------- Слоты ----------

    private fun date(): LocalDate {
        // Даже ошибочная календарная дата занимает свои числа. Иначе после «31 февраля»
        // и ответа «вчера» в черновике остаётся цена или количество 31.
        tokens.forEachIndexed { index, token ->
            if (!token.isNumber) return@forEachIndexed
            if (texts.getOrNull(index + 1)?.let(RuDates::monthOf) != null) {
                used += index
                used += index + 1
                val year = tokens.getOrNull(index + 2)?.number
                if (year != null && year in 1000.0..9999.0) used += index + 2
            }
            if (texts.getOrNull(index + 2) == "назад") used += index..index + 2
        }
        val found = RuDates.extractDate(tokens, ctx.today) ?: return ctx.today
        used += found.used
        return found.value
    }

    /** Деньги: число + валюта, «по N», «за N», «N рублей за литр». */
    private fun money(animal: Boolean = false, sale: Boolean = false): Money? {
        var best: Money? = null
        if (sale && texts.zipWithNext().any { (prep, part) ->
            prep == "за" && (part.startsWith("полкило") || part.startsWith("поллитр") ||
                part.startsWith("пол-") || part in setOf("пол", "половину", "четверть"))
        }) conflictingPrices = true
        val rates = tokens.indices.filterTo(mutableSetOf()) { index ->
            sale && (tokens.saleRateAt(index) != null || tokens.saleRateOne(index - 1))
        }
        for (index in rates) {
            if (tokens.saleRateOne(index - 1)) used += index - 1
            if (Units.isUnitWord(texts[index])) used += index
        }
        tokens.forEachIndexed { i, t ->
            if (!t.isNumber || i in used || t.isDate) return@forEachIndexed
            val next = texts.getOrNull(i + 1)
            val prev = if (i > 0 && (i - 1) !in used) texts[i - 1] else null
            val currency = next?.let { Units.currency(it) }
            if (currency == null && next != null && Units.isUnitWord(next)) return@forEachIndexed
            if (sale && currency == null && next != null && Lexicon.product(next) != null &&
                prev != "по" && tokens.drop(i + 1).any { Units.isCurrencyWord(it.text) }) return@forEachIndexed
            if (animal && prev == "на" && currency == null &&
                (next?.let(Lexicon::isSpeciesWord) == true || texts.getOrNull(i - 2) in setOf("поголовье", "карточку", "количество"))
            ) return@forEachIndexed
            // Слова в ценнике могут отделять сумму от метки поля.
            val priceIndex = if (prev in setOf("стоит", "указана", "указано", "была", "составила", "записана")) i - 2 else i - 1
            val priceLabel = priceIndex !in used && texts.getOrNull(priceIndex) in setOf("цена", "ценой", "цену", "цене", "цены")
            val byRate = prev == "по" || priceLabel && texts.getOrNull(priceIndex - 1) == "по"
            val perUnitByPrev = byRate || priceLabel
            val costLabel = prev?.startsWith("стоим") == true || prev == "стоит"
            val totalByPrev = prev in setOf("за", "на", "итог", "итого", "всего") ||
                !sale && prev?.startsWith("стоим") == true || prev?.startsWith("сумм") == true || prev?.startsWith("общ") == true ||
                prev == "все" && texts.getOrNull(i - 2) == "за" ||
                prev == "партию" && (texts.getOrNull(i - 2) == "за" ||
                    texts.getOrNull(i - 2) == "всю" && texts.getOrNull(i - 3) == "за") ||
                prev?.startsWith("выручил") == true || prev?.startsWith("заплатил") == true ||
                prev?.startsWith("потратил") == true
            val after = i + if (currency == null) 1 else 2
            // Число без валюты перед «за каждое» может быть количеством.
            // Если ставка явно названа дальше, не используем её метку дважды.
            if (sale && currency == null && !perUnitByPrev && !totalByPrev && next == "за" &&
                (after + 1 until tokens.lastIndex).any { pos ->
                    tokens[pos].isNumber && Units.isCurrencyWord(texts[pos + 1])
                }) return@forEachIndexed
            val explicitRate = rates.firstOrNull { index ->
                index == after || index in (after + 1)..(after + 2) && texts.getOrNull(after) == "за" ||
                    index < i && (index + 1 until i).none { pos ->
                        tokens[pos].isNumber || tokens[pos].isDate || Units.isCurrencyWord(texts[pos]) ||
                            texts[pos] in setOf("вчера", "сегодня", "позавчера")
                    }
            }
            val saleTotal = sale && (currency != null || byRate || totalByPrev || priceLabel || costLabel || next == "за") &&
                tokens.saleTotalAt(i, after, rate = explicitRate != null || byRate, ctx = ctx)
            // «Итого за весь товар N» открывает другую сумму, а не уточняет предыдущую ставку.
            val anotherAmount = sale && (after + 1 until tokens.size).any { pos ->
                tokens[pos].isNumber && texts.getOrNull(pos + 1)?.let(Units::isCurrencyWord) == true
            }
            val totalAfter = !anotherAmount && tokens.getOrNull(after + 1)?.isNumber != true &&
                (texts.getOrNull(after) in setOf("всего", "итого") ||
                    !sale && texts.getOrNull(after) == "за" && (
                        texts.getOrNull(after + 1) in setOf("все", "партию") && tokens.getOrNull(after + 2)?.isNumber != true ||
                            texts.getOrNull(after + 1) == "всю" && texts.getOrNull(after + 2) == "партию" &&
                            tokens.getOrNull(after + 3)?.isNumber != true))
            val unitBefore = texts.getOrNull(i - 2) == "за" && prev?.let(Units::isUnitWord) == true
            // «80 рублей за литр» — цена за единицу
            val perUnitByUnit = texts.getOrNull(after) == "за" &&
                texts.getOrNull(after + 1)?.let(Units::isUnitWord) == true
            // У «по … за …» не подставляем единицу товара вместо непонятного знаменателя.
            // Дату уже разобрали до цены и исключили из доступных чисел.
            if (sale && byRate && texts.getOrNull(after) == "за" && !perUnitByUnit &&
                after + 1 !in used && (explicitRate == null || explicitRate <= after)) conflictingPrices = true
            if (currency == null && !perUnitByPrev && !totalByPrev && !totalAfter && !unitBefore &&
                !perUnitByUnit && explicitRate == null && !saleTotal && !(sale && costLabel)) return@forEachIndexed
            val perUnit = explicitRate != null || perUnitByUnit || unitBefore || perUnitByPrev && !totalAfter && !saleTotal
            val rateUnit = when {
                explicitRate != null -> texts[explicitRate]
                unitBefore -> prev
                perUnitByUnit -> texts[after + 1]
                else -> null
            }?.takeUnless { it == "единицу" }?.let { Units.unit(it, true)?.suffix }
            // «12 рублей» без основания неоднозначно и в ответе на вопрос о цене.
            // После перевода десятков в штуки «по 100» может относиться к десятку.
            val needsBasis = explicitRate == null && !saleTotal && !perUnitByUnit && !unitBefore && !totalAfter && !totalByPrev &&
                !byRate && (priceLabel || sale && costLabel || !animal && currency != null) ||
                !animal && grouped && perUnit && rateUnit == null
            val previous = best
            if ((totalAfter || saleTotal) && (byRate || unitBefore || explicitRate != null) ||
                totalByPrev && prev != "за" && perUnitByUnit && !(sale && explicitRate != null) ||
                previous != null && (previous.needsBasis || needsBasis ||
                    (if (perUnit) previous.perUnit else previous.total) != null)
            ) conflictingPrices = true
            best = Money(
                if (perUnit) t.number else previous?.perUnit,
                if (perUnit) previous?.total else t.number,
                rateUnit ?: previous?.rateUnit, needsBasis
            )
            if (explicitRate != null) rates.remove(explicitRate)
            used += i
            if (priceLabel) used += priceIndex
            if (prev != null && (perUnitByPrev || totalByPrev)) used += i - 1
            if (currency != null) used += i + 1
            if (perUnitByUnit) { used += after; used += after + 1 }
            if (unitBefore) { used += i - 2; used += i - 1 }
        }
        return best
    }

    /** Количество: число + единица, «пол-литра», «два десятка». */
    private fun quantity(sale: Boolean = false): Pair<Double, Suffix>? {
        fun measured(value: Double, index: Int, unit: UnitMatch): Pair<Double, Suffix> {
            used += index
            val fraction = texts.getOrNull(index + 2)
            val tail = when (texts.getOrNull(index + 1)) {
                "с" -> RuNumbers.fraction(fraction)
                "без" -> when (fraction) {
                    "четверти" -> -0.25
                    "половины" -> -0.5
                    else -> null
                }
                else -> null
            }
            if (tail != null) used += index + 1..index + 2
            return (value + (tail ?: 0.0)) * unit.multiplier to unit.suffix
        }
        tokens.forEachIndexed { i, t ->
            if (i in used) return@forEachIndexed
            if (t.isNumber && !t.isDate) {
                val next = texts.getOrNull(i + 1)
                val unit = next?.takeIf { (i + 1) !in used }?.let { Units.unit(it, afterNumber = true) }
                if (unit != null) {
                    if (i + 4 < tokens.size && (i + 2..i + 4).none { it in used }) {
                        tokens.subList(i, i + 5).mixedQuantity()?.let {
                            used += i..i + 4
                            return it
                        }
                    }
                    used += i
                    return measured(t.number!!, i + 1, unit)
                }
            }
            // «пол-литра», «полкило», «поллитра»
            val w = t.text.removePrefix("пол").removePrefix("-")
            if (t.text.startsWith("пол") && w.length >= 2 && w != t.text) {
                val unit = Units.unit(w, afterNumber = true) ?: Units.unit(w.removeSuffix("а"), afterNumber = true)
                    ?: if (w.startsWith("кил")) UnitMatch(Suffix.KILOGRAM) else if (w.startsWith("тонн")) UnitMatch(Suffix.TONS) else null
                if (unit != null) {
                    used += i
                    return 0.5 * unit.multiplier to unit.suffix
                }
            }
        }
        val singular = texts.indices.firstOrNull { i ->
            i !in used && texts.getOrNull(i - 1) != "за" && !(sale && tokens.wholeSaleUnitAt(i)) &&
                texts[i] in setOf("килограмм", "кило", "литр", "тонну", "штуку", "десяток", "дюжину")
        }
        if (singular != null) ParseTrace.current?.implicitQuantity = true
        return singular?.let { measured(1.0, it, requireNotNull(Units.unit(texts[it], true))) }
    }

    private fun looseNumberIndices(): List<Int> {
        val result = ArrayList<Int>()
        tokens.forEachIndexed { i, t ->
            if (t.isNumber && !t.isDate && i !in used) {
                result += i
                used += i
            }
        }
        return result
    }

    private fun looseNumbers(): List<Double> = looseNumberIndices().map { tokens[it].number!! }

    private fun looseNumber(): Double? = looseNumbers().firstOrNull()

    /** За числом идёт обычное слово («2 мешка», «3 коробки») — число считает предметы. */
    private fun numberBeforeNoun(index: Int): Boolean {
        val next = texts.getOrNull(index + 1) ?: return false
        if ((index + 1) in used || StopWords.isStop(next) || Units.isCurrencyWord(next) || Units.isUnitWord(next)) return false
        if (Lexicon.isSpeciesWord(next)) return true
        if (Lexicon.product(next) != null) return false
        return next.length >= 3 && tokens[index + 1].number == null
    }

    /** Продукт, который подразумевает глагол или животное: «надоила 12 л от Зорьки» → Молоко. */
    private fun impliedProduct(animal: KnownAnimal?): TitleMatch? {
        val lemma = when {
            texts.any { it.startsWith("надои") || it.startsWith("подои") || it.startsWith("доил") || it.startsWith("надой") } -> "Молоко"
            texts.any { it.startsWith("снесл") } -> "Яйца"
            texts.any { it.startsWith("настриг") } -> "Шерсть"
            texts.any { it.startsWith("накос") } -> "Сено"
            animal != null -> when (AnimalSpecies.resolve(animal.type)) {
                AnimalSpecies.COW, AnimalSpecies.GOAT, AnimalSpecies.SHEEP, AnimalSpecies.HORSE -> "Молоко"
                AnimalSpecies.CHICKEN, AnimalSpecies.QUAIL, AnimalSpecies.DUCK, AnimalSpecies.GOOSE,
                AnimalSpecies.TURKEY, AnimalSpecies.PHEASANT, AnimalSpecies.MUSCOVY_DUCK -> "Яйца"
                else -> null
            }
            else -> null
        } ?: return null
        val known = ctx.productTitles.firstOrNull { normalizeRu(it.title) == normalizeRu(lemma) }
        val lexicon = Lexicon.product(lemma)
        ParseTrace.current?.titleSource = SlotOrigin.IMPLIED
        return TitleMatch(known?.title ?: lemma, known?.suffix ?: lexicon?.defaultSuffix, resolved = true, lexicon = lexicon, origin = known?.origin)
    }

    private fun animal(): KnownAnimal? {
        // «от Зорьки», «у Зорьки»
        texts.forEachIndexed { i, w ->
            if (w in StopWords.ANIMAL_PREPOSITIONS && i + 1 < texts.size && (i + 1) !in used) {
                if (w == "с" && RuNumbers.fraction(texts[i + 1]) != null) return@forEachIndexed
                val next = texts[i + 1]
                var place = i + 1
                while (place < texts.size && texts[place] !in harvestPlaces && placeModifier.matches(texts[place]) &&
                    !Lexicon.isSpeciesWord(texts[place]) &&
                    ctx.animals.none { EntityResolver.wordScore(texts[place], it.name) >= 0.9 }) place++
                if (w in setOf("с", "со") && texts.getOrNull(place) in harvestPlaces ||
                    w == "у" && texts.getOrNull(place) in setOf("забора", "грядки", "теплицы", "сада")) {
                    used += i..place
                    return@forEachIndexed
                }
                if (w == "у" && next in setOf("нас", "меня", "себя")) {
                    used += i..i + 1
                    return@forEachIndexed
                }
                val species = Lexicon.species(texts[i + 1])
                val group = texts[i + 1] in setOf("группы", "группе", "группа", "стада")
                val index = if (species == null && !group) i + 1 else i + 2
                val word = texts.getOrNull(index) ?: return@forEachIndexed
                if (tokens[index].isNumber || word in setOf("сегодня", "вчера", "позавчера")) return@forEachIndexed
                val pool = ctx.animals.filter {
                    (!group || it.isGroup) && (species == null || AnimalSpecies.resolve(it.type) == species.species)
                }
                val matches = EntityResolver.leaders(listOf(word), pool, 0.6) { it.name }.map { it.value }
                used += i..index
                animalChoices = matches.takeUnless { it.size == 1 }
                return matches.singleOrNull()
            }
        }
        // Имя животного где угодно во фразе — только при высокой уверенности
        texts.forEachIndexed { i, w ->
            if (i in used || StopWords.isStop(w) || tokens[i].isNumber) return@forEachIndexed
            val matches = EntityResolver.leaders(listOf(w), ctx.animals, 0.85) { it.name }.map { it.value }
            if (matches.isNotEmpty() && Lexicon.product(w) == null) {
                used += i
                animalChoices = matches.takeIf { it.size > 1 }
                return matches.singleOrNull()
            }
        }
        return null
    }

    private fun buyer(): String? {
        tokens.indices.filterTo(used) { tokens.genericCostBuyer(it) }
        val nameWords = texts.filterIndexed { i, word ->
            i !in used && !tokens[i].isNumber && Lexicon.product(word) == null &&
                !Units.isUnitWord(word) && !Units.isCurrencyWord(word) &&
                (!StopWords.isVerbLike(word) || StopWords.BUYER_MARKERS.any { word.startsWith(it) })
        }
        val named = EntityResolver.namedBuyers(nameWords, ctx.buyers)
        if (named.isNotEmpty()) {
            val parts = named.flatMap { normalizeRu(it).split(Regex("[,\\s-]+")) }
            texts.forEachIndexed { i, word ->
                if (word in nameWords && parts.any { EntityResolver.wordScore(word, it) >= 0.75 }) used += i
            }
            buyerChoices = named.takeIf { it.size > 1 }.orEmpty()
            return named.singleOrNull()
        }
        // Не повторяем поиск по одному слову, если полное имя противоречит справочнику.
        if (EntityResolver.buyerQualifiers(nameWords).isNotEmpty()) return null
        texts.forEachIndexed { i, w ->
            val marker = StopWords.BUYER_MARKERS.any { w.startsWith(it) } || w in StopWords.FOR
            if (marker && i !in used && i + 1 < texts.size && (i + 1) !in used && !tokens[i + 1].isNumber) {
                val raw = texts[i + 1]
                used += i; used += i + 1
                val known = EntityResolver.bestWord(raw, ctx.buyers, 0.7) { it }
                return known?.value ?: Lexicon.buyerNominative(raw)
            }
        }
        texts.forEachIndexed { i, w ->
            if (i in used || StopWords.isStop(w) || tokens[i].isNumber || Units.isUnitWord(w) || Units.isCurrencyWord(w)) return@forEachIndexed
            if (Lexicon.product(w) != null || Lexicon.isSpeciesWord(w)) return@forEachIndexed
            if (EntityResolver.bestWord(w, ctx.productTitles, 0.75) { it.title } != null) return@forEachIndexed
            val known = EntityResolver.bestWord(w, ctx.buyers, 0.8) { it }
            if (known != null) {
                used += i
                return known.value
            }
        }
        // Фамилия в дательном падеже: «Иванову», «Петровой»
        texts.forEachIndexed { i, w ->
            if (i in used || StopWords.isStop(w) || tokens[i].isNumber || Units.isUnitWord(w)) return@forEachIndexed
            if (EntityResolver.bestWord(w, ctx.productTitles, 0.75) { it.title } != null) return@forEachIndexed
            if (w.length >= 6 && (w.endsWith("ову") || w.endsWith("еву") || w.endsWith("ину") || w.endsWith("ыну") || w.endsWith("овой") || w.endsWith("евой") || w.endsWith("иной"))) {
                if (Lexicon.product(w) == null && !Lexicon.isSpeciesWord(w)) {
                    used += i
                    return Lexicon.buyerNominative(w)
                }
            }
        }
        return null
    }

    private fun explicitCategory(): String? {
        texts.forEachIndexed { i, w ->
            if (StopWords.CATEGORY_MARKERS.any { w.startsWith(it) } && i + 1 < texts.size && (i + 1) !in used) {
                val raw = texts[i + 1]
                used += i; used += i + 1
                val known = EntityResolver.bestWord(raw, ctx.expenseCategories, 0.7) { it }
                return known?.value ?: raw.capitalizeRu()
            }
        }
        return null
    }

    private fun knownCategory(): String? {
        if (ctx.expenseCategories.isEmpty()) return null
        texts.forEachIndexed { i, w ->
            if (i in used || StopWords.isStop(w) || tokens[i].isNumber) return@forEachIndexed
            EntityResolver.bestWord(w, ctx.expenseCategories, 0.85) { it }?.let { return it.value }
        }
        return null
    }

    // ---------- Название ----------

    enum class TitleScope { PRODUCTION, SALE, EXPENSE, ANY }

    data class TitleMatch(
        val title: String,
        val suffix: Suffix?,
        val resolved: Boolean,
        val lexicon: LexiconProduct? = null,
        /** Происхождение известного продукта проекта; null — продукта в проекте нет. */
        val origin: com.zaroslikov.domain.models.enums.ProductOrigin? = null
    )

    private fun remainingWords(): List<String> =
        texts.filterIndexed { i, w ->
            i !in used && !tokens[i].isNumber && !tokens[i].isDate && !StopWords.isStop(w) &&
                    !Units.isUnitWord(w) && !Units.isCurrencyWord(w) && w.length >= 2
        }

    /** Услуга «Вывоз навоза» не означает покупку товара «Навоз». */
    private fun namedItem(scope: TitleScope, fallback: () -> TitleMatch?): TitleMatch? {
        val text = source ?: return fallback()
        if ('«' !in text && '"' !in text) return fallback()
        val action = noteStart.find(text)?.let { text.take(it.range.first) } ?: text
        val values = quotedField.findAll(action).filter {
            val label = normalizeRu(it.groupValues[1])
            label in titleLabels || scope == TitleScope.EXPENSE && label in expenseLabels ||
                scope == TitleScope.PRODUCTION && label in productionLabels
        }.toList()
        if (values.isEmpty()) return fallback()
        // Не выбирать один из двух вариантов.
        val field = values.singleOrNull() ?: return null
        if (anotherTitle.containsMatchIn(action.substring(field.range.last + 1))) return null
        val value = (field.groups[2] ?: field.groups[3])?.value?.trim().orEmpty()
        if (value.isBlank()) return null
        val name = normalizeRu(value)
        val product = if (' ' !in name) Lexicon.product(name) else null
        val known = ctx.productTitles.filter { normalizeRu(it.title) == name }
            .maxByOrNull { it.isExpense == (scope == TitleScope.EXPENSE) }
        ParseTrace.current?.titleSource = if (known == null) SlotOrigin.EXPLICIT else SlotOrigin.EXACT_LOOKUP
        return TitleMatch(known?.title ?: value, known?.suffix ?: product?.defaultSuffix,
            resolved = known != null || product != null, lexicon = product, origin = known?.origin)
    }

    companion object {
        internal const val GROUP_PRICE = "grouped_quantity_price"
        private val placeModifier = Regex("""[а-я]+(?:ого|его|ой|ей|ых|их)""")
        private val harvestPlaces = setOf(
            "огорода", "грядки", "грядок", "участка", "поля", "полей", "теплицы", "сада", "пасеки",
            "дерева", "деревьев", "куста", "кустов", "плетей", "делянки", "покоса", "ряда", "рядов",
            "удоя", "надоя", "дойки", "луга", "парника"
        )
        private val amountWords = setOf(
            "вес", "весом", "веса", "масса", "массой", "массу", "объем", "объемом",
            "партия", "партию", "партии", "всю", "вся", "готовой", "готовую", "готовая",
            "выпуск", "выпуска", "сбор", "сбора", "урожай", "урожая", "надой", "надоя",
            "выход", "выхода", "результат", "результате", "итог", "итоге", "составил", "составила",
            "составило", "полученный", "собранных", "собранного", "собранной", "склад"
        )
        private fun nounForm(word: String, name: String): Boolean {
            if (' ' in name || name.length < 4) return false
            val stem = name.dropLast(1)
            if (!word.startsWith(stem)) return false
            val ending = word.substring(stem.length)
            return when (name.last()) {
                'а' -> ending in setOf("у", "ы", "и", "ой")
                'я' -> ending in setOf("ю", "и", "ей")
                'ы', 'и' -> ending == "" || ending == "ов"
                else -> false
            }
        }
        private val titleLabels = setOf("название", "наименование", "товар", "товара", "позицию", "строку")
        private val expenseLabels = setOf("расход", "расхода", "статье", "статья", "покупка", "покупку", "покупки",
            "услуга", "услугу", "услуги", "купил", "купила", "купили")
        private val productionLabels = setOf("продукт", "продукта", "продукция", "продукцию", "продукции")
        private val noteStart = Regex("""(?iu)\b(?:примечани|пометк|заметк|коммент)""")
        private val quotedField = Regex("""(\p{L}+)\s*[:—-]?\s*(?:«([^»]*)»|"([^"]*)")""")
        private val anotherTitle = Regex("""(?iu)^\s*,?\s*(?:или|и)?\s*[«"]""")

        /** Не переносим числа и даты из названия в черновик даже на время уточнения. */
        internal fun quotedFieldHasParameters(text: String, today: LocalDate): Boolean {
            if ('«' !in text && '"' !in text) return false
            val boundary = noteStart.find(text)?.range?.first ?: text.length
            return quotedField.findAll(text).takeWhile { it.range.first < boundary }.any { match ->
                val label = normalizeRu(match.groupValues[1])
                if (label !in titleLabels && label !in expenseLabels && label !in productionLabels) return@any false
                val parts = tokenizeRu(match.groupValues[2] + match.groupValues[3])
                parts.any { it.isNumber || it.isDate || Units.isCurrencyWord(it.text) || Units.isUnitWord(it.text) } ||
                    RuDates.extractDate(parts, today) != null
            }
        }
    }

    /** «Доставка сена» — наименование услуги целиком, сено не поступает на склад. */
    private fun serviceTitle(): TitleMatch? {
        val words = remainingWords()
        val service = when (words.firstOrNull()) {
            "ремонт", "ремонта" -> "Ремонт"
            "доставка", "доставку", "доставки" -> "Доставка"
            "перевозка", "перевозки", "перевозку" -> "Перевозка"
            "аренда", "аренду", "аренды" -> "Аренда"
            "стрижка", "стрижку", "стрижки" -> "Стрижка"
            "услуги", "услуг" -> "Услуги"
            else -> return null
        }
        if (words.size < 2) return null
        return TitleMatch(service + " " + words.drop(1).joinToString(" "), null, true)
    }

    private fun title(scope: TitleScope): TitleMatch? {
        val words = remainingWords()
            .filter { scope == TitleScope.ANY || !Lexicon.isSpeciesWord(it) || Lexicon.product(it) != null }
        if (words.isEmpty()) return null

        // 1. Известные продукты проекта — по всей фразе, затем по словам
        val candidates = when (scope) {
            TitleScope.EXPENSE -> ctx.productTitles.filter { it.isExpense } + ctx.productTitles.filter { !it.isExpense }
            TitleScope.PRODUCTION -> ctx.productTitles.filter { !it.isExpense } + ctx.productTitles.filter { it.isExpense }
            else -> ctx.productTitles
        }
        val titles = candidates.distinctBy { normalizeRu(it.title) }
        val leaders = EntityResolver.leaders(words, titles, 0.75) { it.title }
        if (leaders.size > 1) return null
        leaders.singleOrNull()?.let {
            ParseTrace.current?.titleSource = if (it.score == 1.0) SlotOrigin.EXACT_LOOKUP else SlotOrigin.FUZZY_LOOKUP
            return TitleMatch(it.value.title, it.value.suffix, resolved = true, origin = it.value.origin)
        }
        // У глагольного и именного окончаний может совпасть написание. Проверяем
        // падеж целого существительного, без поиска по произвольному префиксу.
        if (scope == TitleScope.PRODUCTION || scope == TitleScope.SALE) {
            val noun = words.filterNot { it in amountWords }.singleOrNull()
            if (noun != null && noun.length >= 4 && Lexicon.product(noun) == null &&
                titles.none { normalizeRu(it.title) in words }) {
                val matches = titles.filter { nounForm(noun, normalizeRu(it.title)) }
                if (matches.size > 1) return null
                matches.singleOrNull()?.let {
                    ParseTrace.current?.titleSource = SlotOrigin.FUZZY_LOOKUP
                    return TitleMatch(it.title, it.suffix, resolved = true, origin = it.origin)
                }
            }
        }
        val bestByWord = words.mapNotNull { w -> EntityResolver.bestWord(w, titles, 0.75) { it.title }?.let { m -> w to m } }
            .maxByOrNull { it.second.score }
        // Слово из фразы совпало с продуктом проекта — берём его, остальные слова считаем уточнением
        if (bestByWord != null && (words.size == 1 || bestByWord.second.score >= 0.9)) {
            ParseTrace.current?.titleSource = if (bestByWord.second.score == 1.0) SlotOrigin.EXACT_LOOKUP else SlotOrigin.FUZZY_LOOKUP
            if (words.size > 1) ParseTrace.current?.flags?.add(DiagnosticFlag.UNHANDLED)
            return TitleMatch(bestByWord.second.value.title, bestByWord.second.value.suffix, resolved = true, origin = bestByWord.second.value.origin)
        }

        // 2. Встроенный лексикон: «молока» → «Молоко»; из вложенных берём самый длинный («Козье молоко»)
        val lexiconHits = words.mapNotNull { Lexicon.product(it) }.distinct()
        if (lexiconHits.isNotEmpty()) {
            ParseTrace.current?.titleSource = SlotOrigin.LEXICON
            if (words.any { Lexicon.product(it) == null }) ParseTrace.current?.flags?.add(DiagnosticFlag.UNHANDLED)
            val lemma = lexiconHits.maxByOrNull { hit -> hit.lemma.length }!!
            val preferred = lexiconHits.firstOrNull { hit -> lexiconHits.any { other -> other != hit && hit.lemma.contains(other.lemma, ignoreCase = true) } } ?: lemma
            // Если лексикон знает слово, а в проекте есть продукт с таким названием — суффикс берём из проекта
            val known = ctx.productTitles.firstOrNull { normalizeRu(it.title) == normalizeRu(preferred.lemma) }
            return TitleMatch(known?.title ?: preferred.lemma, known?.suffix ?: preferred.defaultSuffix, resolved = true, lexicon = preferred, origin = known?.origin)
        }

        // 3. Сырые слова пользователя
        return TitleMatch(words.joinToString(" ").capitalizeRu(), null, resolved = false)
    }
}

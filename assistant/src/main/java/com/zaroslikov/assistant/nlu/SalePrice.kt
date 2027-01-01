package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix

/** После проверки команды в ней остаётся только ставка. Сверяем обе исходные суммы с ней и с итогом. */
internal fun List<Token>.verifiedSalePair(command: ParsedCommand.AddSale): Boolean {
    val count = command.count?.takeIf { it.isFinite() } ?: return false
    val rate = command.pricePerUnit?.takeIf { it.isFinite() } ?: return false
    if (command.priceTotal != null || command.missingSlot() != null) return false
    val prices = indices.mapNotNull { i ->
        val value = this[i].number ?: return@mapNotNull null
        val next = getOrNull(i + 1)?.text
        val label = getOrNull(i - 1)?.text
        val currency = next != null && Units.isCurrencyWord(next)
        val measured = next != null && (Units.isUnitWord(next) || Lexicon.product(next) != null)
        value.takeIf { currency || !measured && (label == "по" || label in amounts) }
    }
    if (prices.size != 2 || prices.any { !it.isFinite() }) return false
    val total = count.toBigDecimal() * rate.toBigDecimal()
    return prices.indices.any { i ->
        prices[i] == rate && prices[1 - i].toBigDecimal().compareTo(total) == 0
    }
}

private val priceLabels = setOf("цена", "цену", "ценой", "цене", "цены", "стоимость", "стоимостью")
private val each = setOf("каждый", "каждая", "каждую", "каждое", "каждого", "каждой")
private val rateVerbs = setOf("стоит", "обходится", "стоил", "стоила", "стоило")

/** «За 1 кг» может быть и количеством. Нужна метка тарифа или отдельное количество. */
internal fun List<Token>.saleRateOne(index: Int): Boolean {
    val one = getOrNull(index) ?: return false
    if (one.number != 1.0 || one.precisionLost) return false
    val unit = getOrNull(index + 1)?.text ?: return false
    if (!Units.isUnitWord(unit) && Lexicon.product(unit)?.defaultSuffix != Suffix.PIECES)
        return false
    val before = getOrNull(index - 1)?.text
    if (before in priceLabels || before == "за" && getOrNull(index - 2)?.text in priceLabels) return true
    if (before != "за") return false
    return indices.any { i ->
        i != index && this[i].isNumber && getOrNull(i - 1)?.text != "за" &&
            getOrNull(i + 1)?.text?.let { Units.isUnitWord(it) || Lexicon.product(it) != null } == true
    }
}

/** Индекс единицы цены, в том числе когда цена предшествует количеству. */
internal fun List<Token>.saleRateAt(index: Int): UnitMatch? {
    val word = getOrNull(index)?.text ?: return null
    val previous = getOrNull(index - 1)
    if (word in each) {
        // Без существительного «каждое» должно примыкать к самой ставке.
        // «Каждый день» и «за каждую партию» не обозначают цену штуки.
        val next = getOrNull(index + 1)
        val followsAmount = previous?.let { it.isNumber || Units.isCurrencyWord(it.text) } == true ||
            previous?.text == "за" && getOrNull(index - 2)?.let { it.isNumber || Units.isCurrencyWord(it.text) } == true
        val precedesAmount = next?.isNumber == true || next?.text in rateVerbs ||
            next?.text in setOf("по", "за", "взяли", "взял", "взяла", "дали") || next?.text in payments
        val piece = next?.text?.let(Lexicon::product)?.defaultSuffix == Suffix.PIECES
        val date = next?.isDate == true || next?.text in setOf("сегодня", "вчера", "позавчера")
        return UnitMatch(Suffix.PIECES).takeIf { piece || precedesAmount || (next == null || date) && followsAmount }
    }
    val one = previous?.number == 1.0 && saleRateOne(index - 1)
    if (!one && previous?.isNumber == true) return null
    if (one && Lexicon.product(word)?.defaultSuffix == Suffix.PIECES) return UnitMatch(Suffix.PIECES)
    val unit = Units.unit(word, true) ?: return null
    if (word == "единицу") return null
    return unit.takeIf {
        one || previous?.text == "за" || previous?.text in each || previous?.text in priceLabels ||
            getOrNull(index + 1)?.text in rateVerbs
    }
}

private val amounts = setOf("итог", "итоге", "итого", "всего", "суммарно", "сумма", "сумму", "сумме", "суммой",
    "выручка", "выручку", "выручки", "получено", "оплачено", "заплачено")
private val overall = setOf("общая", "общую", "общей", "полная", "итоговая", "вся", "всю")
private val whole = setOf("весь", "вся", "все", "всю", "всего", "всей", "всем", "всему", "всех", "всеми",
    "оба", "обе", "обоих", "обеих", "целый", "целая", "целое", "целые", "целую", "целой", "целого", "целых")
private val demonstratives = setOf("этот", "эта", "эту", "эти", "это", "данный", "данную", "данные", "данное")
private val togetherWords = setOf("вместе", "сразу", "разом", "целиком", "полностью", "суммарно")
private val serviceWords = listOf("доставк", "перевозк", "услуг", "пересыл", "транспортиров", "упаковк",
    "погруз", "разгруз", "комисси", "хранени", "обслуживани", "аренд", "страховани", "сортировк", "фасовк")
// Название целого и, только для счётных групп, размер в штуках для сверки количества.
private val saleGroups = buildMap<String, Double?> {
    fun forms(vararg stems: String, endings: String, pieces: Double? = null) {
        for (stem in stems) for (ending in endings.split('|')) put(stem + ending, pieces)
    }
    // Предмет сделки и торговые группы.
    forms("товар", "заказ", "лот", "набор", "комплект", "ассортимент", "объем", "вес",
        "сбор", "улов", "выход", "запас", "плод", "предмет", "экземпляр", endings = "|а|у|ом|е|ы|ов|ам|ами|ах")
    forms("парти", "продукци", "порци", "позици", endings = "я|и|ю|ей|й|ям|ями|ях")
    forms("издели", endings = "е|я|ю|ем|и|й|ям|ями|ях")
    forms("содержим", endings = "ое|ого|ому|ым|ом")
    forms("сделк", "покупк", "поставк", "отгрузк", "головк", "охапк", "заготовк", "вязанк",
        "стопк", "гроздк", "тушк", endings = "а|и|у|е|ой|ам|ами|ах")
    forms("сделок", "покупок", "поставок", "отгрузок", "головок", "охапок", "заготовок", "вязанок",
        "стопок", "гроздок", "тушек", endings = "")
    forms("продаж", endings = "а|и|у|е|ей||ам|ами|ах")
    forms("количеств", "множеств", endings = "о|а|у|ом|е")
    // Совокупности, физические части и счётные группы.
    forms("урожа", "надо", "удо", endings = "й|я|ю|ем|е|и|ев|ям|ями|ях")
    forms("поголовь", "сырь", endings = "е|я|ю|ем")
    forms("част", "совокупност", "грозд", "горст", endings = "ь|и|ью|ей|ям|ями|ях")
    forms("групп", "масс", "кип", endings = "а|ы|у|е|ой||ам|ами|ах")
    forms("куч", "поклаж", "туш", endings = "а|и|у|е|ей||ам|ами|ах")
    forms("поленниц", endings = "а|ы|у|е|ей||ам|ами|ах")
    forms("остаток", "кусок", "выводок", "излишек", "сверток", endings = "")
    forms("остатк", "куск", "выводк", "излишк", "свертк", endings = "а|у|ом|е|и|ов|ам|ами|ах")
    // Результаты работ и способы объединения уже измеренного товара.
    forms("выпуск", "намолот", "настриг", "приплод", "укос", "груз", "сноп", "срез", "привес", "кочан",
        "результат", "продукт", "резерв", "припас", "припек", "замес", "блок", "брикет",
        endings = "|а|у|ом|е|ы|ов|ам|ами|ах")
    forms("стог", "ворох", endings = "|а|у|ом|е|ов|ам|ами|ах")
    forms("штабел", endings = "ь|я|ю|ем|е|и|ей|ям|ями|ях")
    forms("копн", endings = "а|ы|у|е|ой|ам|ами|ах")
    put("копен", null)
    val ten = requireNotNull(Units.unit("десяток", true)).multiplier
    val dozen = requireNotNull(Units.unit("дюжина", true)).multiplier
    put("десяток", ten)
    forms("десятк", endings = "а|у|ом|е|и|ов|ам|ами|ах", pieces = ten)
    forms("дюжин", endings = "а|ы|у|е|ой||ам|ами|ах", pieces = dozen)
    forms("сотн", endings = "я|и|ю|е|ей|ям|ями|ях", pieces = 100.0)
    put("сотен", 100.0)
}
private val periods = listOf("день", "дня", "дне", "дни", "недел", "месяц", "год", "сутк", "смен", "врем",
    "утро", "утра", "вечер", "период", "сезон",
    "лето", "лета", "осен", "весн", "зим", "квартал", "выходн", "полугод", "ночь", "ночи")
private val batchPrepositions = setOf("за", "со", "с", "от", "по")
private val batchPronouns = setOf("них", "нее", "него")
private val payments = setOf("получили", "получил", "получила", "поступило", "поступили", "заплатил",
    "заплатили", "заплатила", "оплатил", "оплатили", "оплатила", "выручил", "выручила", "выручили")
private val links = setOf("покупки", "продажи", "сделки", "к", "оплате", "составила", "составил", "составило",
    "вышло", "вышла", "равна", "равен", "равно",
    "обошлась", "обошелся", "обошлось", "обошлись", "в", "дали", "взял", "взяла", "взяли",
    "отдали", "отдал", "отдала", "мне", "нам", "денег", "деньги")

private val hours = setOf("час", "часа", "часу", "часом", "часе", "часы", "часов", "часам", "часами", "часах")
private fun isPeriod(word: String) = word in hours || periods.any(word::startsWith) || RuDates.monthOf(word) != null
private val adjectiveEnding = Regex("""(?:ый|ий|ой|ая|яя|ую|юю|ое|ее|ие|ые|ого|его|ей|ых|их)$""")
private fun isModifier(word: String) = word in demonstratives ||
    word !in whole && word !in each && word !in saleGroups && !isPeriod(word) &&
        serviceWords.none(word::startsWith) && adjectiveEnding.containsMatchIn(word)

/** До определяемого слова допустимы только определения, без перехода через другое имя или число. */
internal fun List<Token>.saleGroupMarker(index: Int): Int? {
    var i = index - 1
    while (i >= 0 && isModifier(this[i].text)) i--
    return i.takeIf { getOrNull(it)?.text in whole }
}

/** Итог за период или повторяющаяся продажа не задают дату одной операции. */
internal fun List<Token>.saleSpansPeriod(): Boolean = indices.any { i ->
    val marker = this[i].text
    if (marker !in each && marker !in whole && marker !in demonstratives) return@any false
    for (j in i + 1 until size) {
        val word = this[j].text
        if (isPeriod(word)) return@any true
        if (this[j].isNumber || word in StopWords.PREPOSITIONS || Units.isUnitWord(word) ||
            word in amounts || word in payments || word in priceLabels || Lexicon.product(word) != null ||
            !isModifier(word)) break
    }
    false
}

/** В «за всю дюжину» единица уточняет цену и не задаёт количество второй раз. */
internal fun List<Token>.wholeSaleUnitAt(index: Int): Boolean =
    Units.isUnitWord(this[index].text) && saleGroupMarker(index) != null

/** Пустая или возвратная тара продаётся отдельно от своего содержимого. */
internal fun List<Token>.separatePackageAt(index: Int): Boolean {
    for (step in listOf(-1, 1)) {
        var i = index + step
        while (i in indices && isModifier(this[i].text)) {
            val word = this[i].text
            if (word.startsWith("пуст") || word.startsWith("порожн") ||
                word.startsWith("возвратн") || word.startsWith("залогов")) return true
            i += step
        }
        // «За весь пакет услуг» не относится к содержимому тары.
        if (step > 0 && i in indices && serviceWords.any(this[i].text::startsWith)) return true
    }
    return false
}

/** Услуга должна быть именно объектом оплаты. «С доставкой» не меняет цену товара. */
private fun List<Token>.nonGoodsPaymentAt(index: Int): Boolean {
    val noun = this[index].text
    if (noun.startsWith("залог")) return getOrNull(index - 1)?.text != "без"
    if (serviceWords.none(noun::startsWith) && noun !in setOf("тара", "тару", "тары") &&
        !(noun.isSalePackage() && separatePackageAt(index))) return false
    var i = index - 1
    while (i >= 0 && (this[i].text in whole || this[i].text in each || isModifier(this[i].text))) i--
    val link = getOrNull(i)?.text
    return link == "за" || link in priceLabels || link in amounts ||
        link in saleGroups && saleGroupMarker(i)?.let { getOrNull(it - 1)?.text == "за" } == true
}

/** Специфичная группа уточняет уже выбранный товар, но не задаёт его название или размер. */
private fun compatibleGroup(noun: String, title: String?, suffix: Suffix?): Boolean {
    val words = title?.let(::normalizeRu)?.split(' ').orEmpty()
    fun named(vararg names: String) = names.any { it in words }
    return when {
        noun.startsWith("улов") -> named("рыба")
        noun.startsWith("надо") || noun.startsWith("удо") -> named("молоко")
        noun.startsWith("настриг") -> named("шерсть")
        noun.startsWith("стог") || noun.startsWith("копн") || noun == "копен" || noun.startsWith("укос") ->
            named("сено", "солома", "трава")
        noun.startsWith("намолот") -> named("зерно", "пшеница", "овес", "ячмень", "рожь", "кукуруза")
        noun.startsWith("поленниц") -> named("дрова") && suffix == Suffix.CUBIC_METERS
        noun.startsWith("кочан") -> named("капуста")
        noun.startsWith("головк") || noun == "головок" ->
            suffix != Suffix.HEADS && named("сыр", "брынза", "капуста", "чеснок", "лук")
        noun.startsWith("туш") -> suffix in setOf(Suffix.GRAM, Suffix.KILOGRAM, Suffix.TONS) &&
            named("мясо", "рыба", "свинина", "говядина", "баранина", "крольчатина", "курятина")
        else -> true
    }
}

/** Сверяем уже разобранное количество, даже если итог дополнительно указан глаголом оплаты. */
internal fun List<Token>.conflictingSaleGroup(count: Double, suffix: Suffix?, title: String? = null): Boolean = indices.any { i ->
    if (nonGoodsPaymentAt(i)) return@any true
    val noun = this[i].text
    if (noun !in saleGroups && !Units.isUnitWord(noun)) return@any false
    // В «два десятка» группа задаёт само количество, сравнивать его не с чем.
    val marker = saleGroupMarker(i)?.let { this[it].text } ?: return@any false
    val groupSize = saleGroups[noun]
    if (groupSize == null) {
        val unit = Units.unit(noun, true) ?: return@any !compatibleGroup(noun, title, suffix)
        return@any suffix != null && Units.convert(1.0, unit.suffix, suffix) == null
    }
    if (suffix != null && suffix != Suffix.PIECES) return@any true
    when (marker) {
        "оба", "обе", "обоих", "обеих" -> count != 2 * groupSize
        "все", "всех", "всеми", "целые", "целых" -> count <= groupSize || count % groupSize != 0.0
        else -> count != groupSize
    }
}

private fun List<Token>.hasSoldQuantity(ctx: NluContext): Boolean = indices.any { k ->
    if (!this[k].isNumber || saleRateOne(k)) return@any false
    val word = getOrNull(k + 1)?.text ?: return@any false
    if (Units.isUnitWord(word)) return@any true
    val product = Lexicon.product(word)
    val entries = ctx.productTitles.filter {
        EntityResolver.wordScore(word, it.title) >= 0.9 ||
            product != null && normalizeRu(product.lemma) == normalizeRu(it.title)
    }
    if (entries.isEmpty()) product?.defaultSuffix == Suffix.PIECES
    else entries.all { it.suffix == Suffix.PIECES }
}

private fun NluContext.productName(word: String): String? {
    val lemma = Lexicon.product(word)?.lemma
    if (lemma != null) return normalizeRu(lemma)
    return productTitles.map { normalizeRu(it.title) }.distinct()
        .singleOrNull { EntityResolver.wordScore(word, it) >= 0.9 }
}

/** «Эти» может отсылать только к уже названному товару, а не к новой позиции. */
private fun List<Token>.refersToSoldProduct(index: Int, ctx: NluContext, requirePrevious: Boolean = false): Boolean {
    val product = getOrNull(index)?.text?.let(ctx::productName) ?: return false
    if (!hasSoldQuantity(ctx)) return false
    if (requirePrevious && (0 until index).none { ctx.productName(this[it].text) == product }) return false
    // В «за весь творог … вес …» единственное название может предшествовать измерению.
    return none { token ->
        !token.text.isSalePackage() && serviceWords.none(token.text::startsWith) &&
            ctx.productName(token.text)?.let { it != product } == true
    }
}

/** Проверяем, к чему относится «весь»: к товару, к партии или к периоду. */
private fun List<Token>.wholeBatch(range: IntRange, ctx: NluContext): Boolean {
    for (i in range) {
        val word = this[i].text
        val before = getOrNull(i - 1)?.text
        if (before == "за" && word in demonstratives && refersToSoldProduct(i + 1, ctx, requirePrevious = true)) return true
        if (before == "за" && (word in batchPronouns || word == "партию" || word == "товар" ||
                word.startsWith("проданн"))) return true
        if (word !in whole) continue
        val linked = before in batchPrepositions || before in priceLabels || before in amounts
        val together = (i + 1..range.last).any { this[it].text in togetherWords }
        val subject = word in setOf("вся", "весь", "все", "целая", "целый", "целое", "целые") &&
            getOrNull(i + 1)?.text in saleGroups && getOrNull(i + 2)?.text in links
        if (!linked && !together && !subject) continue
        // Усилитель может завершать «за всё», но не заменяет следующее существительное.
        if (word == "все" && before == "за" &&
            (i + 1..range.last).all { this[it].text in togetherWords } &&
            (range.last == lastIndex || getOrNull(range.last + 1)?.isNumber == true)) return true
        for (j in i + 1..range.last) {
            val noun = this[j].text
            if (noun in each || isPeriod(noun) || serviceWords.any(noun::startsWith)) break
            if (noun in saleGroups) {
                // «Набор услуг» и «объём перевозки» не относятся к проданным предметам.
                val next = (j + 1..range.last).firstOrNull { !isModifier(this[it].text) }?.let { this[it].text }
                if (next != null && serviceWords.any(next::startsWith)) return false
                val product = next?.let(ctx::productName)
                if (product != null && (0 until i).any { k ->
                        ctx.productName(this[k].text)?.let { it != product } == true
                    }) return false
                return hasSoldQuantity(ctx)
            }
            if (noun in priceLabels || noun in batchPrepositions || noun in amounts ||
                noun in links || noun in payments || noun == "вместе") break
            if (Units.isUnitWord(noun)) return true
            if (this[j].isNumber || isModifier(noun)) continue
            if (noun.isSalePackage()) return measuredSaleBatch(ctx, packageIndex = j)
            if (refersToSoldProduct(j, ctx)) return true
            break
        }
    }
    return false
}

/** Метка относится к конкретной сумме. В «по 80, итого 320» у чисел разные основания. */
internal fun List<Token>.saleTotalAt(index: Int, after: Int, rate: Boolean, ctx: NluContext): Boolean {
    fun word(i: Int) = getOrNull(i)?.text
    fun boundary(i: Int): Boolean {
        val t = this[i]
        return t.isDate || t.text in setOf("вчера", "сегодня", "позавчера") || Units.isCurrencyWord(t.text) ||
            t.isNumber && word(i + 1)?.let(Units::isCurrencyWord) == true
    }
    val start = (index - 1 downTo 0).firstOrNull(::boundary)?.plus(1) ?: 0
    val end = (after until size).firstOrNull(::boundary) ?: size
    // В «по N за кг, за всю партию M» группа после ставки относится к следующей сумме.
    val anotherPrice = end < size && this[end].isNumber
    if (wholeBatch(start until index, ctx) || !(rate && anotherPrice) && wholeBatch(after until end, ctx)) return true
    for (i in index - 1 downTo start) {
        val w = this[i].text
        if (w in amounts || w in priceLabels && word(i - 1) in overall ||
            w == "сложности" && word(i - 1) == "общей" && word(i - 2) == "в" ||
            w == "кассу" && word(i - 1) == "в") return true
        // «За литр заплатили» описывает ставку. Глагол оплаты сам по себе её не опровергает.
        if (w in payments) {
            if (!rate) return true
            continue
        }
        if (w !in links && !genericCostBuyer(i)) {
            // «Выручка от продажи N … составила», «за все проданные N … взял».
            // Через количество можно пройти только к явному описанию выручки за товар.
            // Длина названия товара произвольна. Новое поле или другая сумма ограничивают поиск.
            val quantity = (i downTo start).firstOrNull { j ->
                val token = this[j]
                token.isNumber || token.isDate || Units.isCurrencyWord(token.text) ||
                    token.text in priceLabels || token.text in amounts || token.text in setOf("по", "за", "стоит")
            } ?: return false
            if (!this[quantity].isNumber || quantity == i || saleRateOne(quantity)) return false
            val before = word(quantity - 1)
            val prep = if (before in setOf("продажи", "продажу", "реализации", "реализацию")) quantity - 2 else quantity - 1
            val marker = word(prep - 1)
            return word(prep) in setOf("за", "от", "с") &&
                (marker in amounts || marker in payments || marker in setOf("денег", "деньги"))
        }
    }
    return false
}

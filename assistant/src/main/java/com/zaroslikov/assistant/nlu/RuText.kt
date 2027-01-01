package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix

/**
 * Токен нормализованной фразы. [number] заполнен у числовых токенов (цифрами или словами,
 * уже слитых в одно значение). [isDate] — токен вида `15.10.2026`.
 */
data class Token(
    val text: String,
    val number: Double? = null,
    val isDate: Boolean = false,
    val precisionLost: Boolean = false
) {
    val isNumber: Boolean get() = number != null
}

/** Приводит текст к виду для сравнения: нижний регистр, «ё» → «е», пробелы по краям. */
fun normalizeRu(value: String): String = value.trim().lowercase().replace('ё', 'е')

// Дата — только с годом: «15.10.2026»; «2.5» без года считается дробью 2,5
private val DATE_TOKEN = Regex("""^\d{1,2}\.\d{1,2}\.\d{2,4}$""")
private val DECIMAL_TOKEN = Regex("""^\d+(?:[.,]\d+)?$""")
private val NUMBER_WITH_UNIT = Regex("""^(\d+(?:[.,]\d+)?)([а-яa-z]+\.?)$""")
private val INTEGER_TOKEN = Regex("""^\d+$""")
private val KOPECKS = setOf("коп", "копейка", "копейки", "копеек", "копейку", "копейке", "копейками", "копейках")
private val MONEY_PREPOSITIONS = setOf("за", "на", "по", "сумма", "сумму", "суммой", "стоимостью", "цена", "ценой", "цену")

/**
 * Разбивает фразу на токены: убирает пунктуацию, отделяет «10л» → «10», «л», сливает
 * числительные словами («двадцать пять» → 25) и тысячи с пробелом («1 500» → 1500).
 */
fun tokenizeRu(text: String): List<Token> {
    val trace = ParseTrace.current?.takeIf { it.tokens == null }
    val prepared = TokenSource(text, trace != null)
        .replace("₽", " руб ")
        .replace("€", " евро ")
        .replace("$", " usd ")
        .replace("₸", " тенге ")
        .replace(Regex("""(?<![\p{L}\d])[-−–—](?=\s*([\p{L}\d]+))""")) { sign ->
            val next = sign.groupValues[1]
            if (next.first().isDigit() || RuNumbers.isNumberWord(next) || next.startsWith("пол")) " минус " else " "
        }
        .replace("руб.", " руб ")
    // В тарифе «12 руб/шт» косая черта задаёт единицу цены. Дроби и другие сочетания не меняем.
    prepared.replace(Regex("""/(?=\s*([а-я]+))""")) { slash ->
        val before = prepared.value.take(slash.range.first).trimEnd().takeLastWhile { it.isLetter() }
        if (Units.isCurrencyWord(before) && Units.isUnitWord(slash.groupValues[1])) " за " else " "
    }
        .replace(Regex("""(?<!\p{L})за\s+кажд(?:ый|ую|ое)\s+(?=([а-я]+))""")) {
            if (Units.isUnitWord(it.groupValues[1])) "за " else it.value
        }
        .replace(Regex("""[!?;:()"«»„“”'+*/\\\[\]{}<>=_%№|]"""), " ")
        // точка/запятая внутри числа или даты остаются, остальные — разделители
        .replace(Regex("""(?<!\d)[.,]|[.,](?!\d)"""), " ")
    val raw = Regex("""[^\s\p{Zs}]+""").findAll(prepared.value)

    val split = ArrayList<String>()
    val offsets = trace?.let { ArrayList<IntRange>() }
    for (part in raw) {
        val word = part.value
        if (word.isBlank()) continue
        val m = NUMBER_WITH_UNIT.matchEntire(word)
        if (m != null && !DATE_TOKEN.matches(word)) {
            split += m.groupValues[1]
            split += m.groupValues[2].trimEnd('.')
            val middle = part.range.first + m.groupValues[1].length
            offsets?.add(prepared.sourceRange(part.range.first until middle))
            offsets?.add(prepared.sourceRange(middle..part.range.last))
        } else {
            split += word.trimEnd('.')
            offsets?.add(prepared.sourceRange(part.range))
        }
    }

    val tokens = ArrayList<Token>()
    var i = 0
    while (i < split.size) {
        val start = i
        val negative = split[i] == "минус" && i + 1 < split.size &&
            (DECIMAL_TOKEN.matches(split[i + 1]) || RuNumbers.isNumberWord(split[i + 1]))
        if (negative) i++
        val word = split[i]
        when {
            DATE_TOKEN.matches(word) -> {
                tokens += Token(word, isDate = true); i++
            }

            DECIMAL_TOKEN.matches(word) -> {
                var digits = word.replace(',', '.')
                var consumed = 1
                // «за 1 500 рублей» — тысячи, разделённые пробелом: короткое целое и ровно три цифры за ним,
                // только рядом с ценой, единицей или товаром — иначе «продал 3 400» потеряет количество
                if (INTEGER_TOKEN.matches(word) && word.length <= 3) {
                    var end = i + 1
                    while (end < split.size && split[end].length == 3 && INTEGER_TOKEN.matches(split[end])) end++
                    val prev = i - if (negative) 2 else 1
                    if (end > i + 1 && (split.getOrNull(prev) in MONEY_PREPOSITIONS ||
                            split.getOrNull(end)?.let {
                                Units.isCurrencyWord(it) || Units.isUnitWord(it) || Lexicon.product(it) != null
                            } == true)) {
                        digits = split.subList(i, end).joinToString("")
                        consumed = end - i
                    }
                }
                // До пересчёта единиц проверяем, что формат предложения v1 сохранит все цифры.
                val decimal = digits.toBigDecimal()
                var value = decimal.toDouble()
                val lost = value.isFinite() && value.toBigDecimal().compareTo(decimal) != 0
                // «2 с половиной»
                val fraction = RuNumbers.fraction(split.getOrNull(i + consumed + 1))
                if (fraction != null && split[i + consumed] == "с") {
                    value += fraction
                    consumed += 2
                }
                if (i + consumed < split.size && RuNumbers.isScale(split[i + consumed])) {
                    val scaled = RuNumbers.parseWords(split, i + consumed, value)
                    value = scaled.value
                    consumed += scaled.consumed
                }
                tokens += Token(word, number = value, precisionLost = lost)
                i += consumed
            }

            RuNumbers.isNumberWord(word) -> {
                val parsed = RuNumbers.parseWords(split, i)
                tokens += Token(split.subList(i, i + parsed.consumed).joinToString(" "), number = parsed.value)
                i += parsed.consumed
            }

            else -> {
                tokens += Token(word); i++
            }
        }
        if (negative) {
            val amount = tokens.last()
            tokens[tokens.lastIndex] = amount.copy(text = "-" + amount.text, number = -amount.number!!)
        }
        if (offsets != null) trace.spans += offsets[start].first..offsets[i - 1].last
    }
    mergeKopecks(tokens, trace?.spans)
    // В «по 12 руб. за 1 шт.» единица относится к тарифу, а не ко второму количеству.
    for (index in tokens.lastIndex - 1 downTo 3) {
        val one = tokens[index]
        if (one.text != "1" || one.number != 1.0 || one.precisionLost || tokens[index - 1].text != "за" ||
            !Units.isUnitWord(tokens[index + 1].text)) continue
        val price = if (Units.isCurrencyWord(tokens[index - 2].text)) index - 3 else index - 2
        if (!tokens[price].isNumber || tokens.getOrNull(price - 1)?.text != "по") continue
        tokens.removeAt(index)
        trace?.spans?.removeAt(index)
    }
    trace?.tokens = tokens
    return tokens
}

/** «13 рублей 75 копеек» даёт одну сумму и одну валюту, а не количество 75. */
private fun mergeKopecks(tokens: MutableList<Token>, spans: MutableList<IntRange>?) {
    var i = 0
    while (i < tokens.size) {
        val token = tokens[i]
        if (StopWords.NOTE_MARKERS.any(token.text::startsWith)) break
        if (token.text !in KOPECKS) {
            i++
            continue
        }
        val major = tokens.getOrNull(i - 3)
        val minor = tokens.getOrNull(i - 1)
        val rubles = major?.number
        val kopecks = minor?.number
        // Неразобранные копейки нельзя молча отбросить и показать только рубли.
        if (rubles == null || !rubles.isFinite() || rubles % 1.0 != 0.0 || major.precisionLost ||
            major.text.any { it == '.' || it == ',' } ||
            Units.currency(tokens[i - 2].text) != Suffix.RUBLE ||
            kopecks == null || kopecks !in 0.0..99.0 || kopecks % 1.0 != 0.0 ||
            minor.precisionLost || minor.text.startsWith("-") || minor.text.any { it == '.' || it == ',' }
        ) {
            tokens[i] = token.copy(precisionLost = true)
            i++
            continue
        }
        val absolute = rubles.toBigDecimal().abs() + kopecks.toBigDecimal().movePointLeft(2)
        val amount = if (major.text.startsWith("-")) -absolute else absolute
        val value = amount.toDouble()
        val lost = !value.isFinite() || value.toBigDecimal().compareTo(amount) != 0
        tokens[i - 3] = Token(amount.toPlainString(), value, precisionLost = lost)
        tokens.subList(i - 1, i + 1).clear()
        if (spans != null) {
            spans[i - 3] = spans[i - 3].first..spans[i - 1].last
            spans[i - 2] = spans[i]
            spans.subList(i - 1, i + 1).clear()
        }
        i--
    }
}

/** Расстояние Левенштейна — для нечёткого сравнения названий. */
fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var prev = IntArray(b.length + 1) { it }
    var cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
        }
        val t = prev; prev = cur; cur = t
    }
    return prev[b.length]
}

/** Первая буква заглавная, остальное как есть. */
fun String.capitalizeRu(): String =
    if (isEmpty()) this else substring(0, 1).uppercase() + substring(1)

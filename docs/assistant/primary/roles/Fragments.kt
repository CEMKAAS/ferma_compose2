package com.zaroslikov.assistant.nlu

import java.time.LocalDate

// Индексы в исходной строке Kotlin, конец не включён.
data class Frag(val start: Int, val end: Int, val kind: String, val value: String)

private data class Part(val start: Int, val end: Int, val word: String)
private val lexeme = Regex("""\d{1,2}\.\d{1,2}\.\d{2,4}|\d+(?:[.,]\d+)?|[мМ]3|\p{L}+|[₽€$₸]|(?<![\p{L}\d])[-−–—+]""")
private val symbols = mapOf("₽" to "руб", "€" to "евро", "$" to "usd", "₸" to "тенге")
private val codes = mapOf(
    "л" to "l", "мл" to "ml", "кг" to "kg", "г" to "g", "т" to "t", "шт" to "pcs",
    "гол" to "heads", "ед" to "units", "м³" to "m3", "м" to "m", "см" to "cm", "мм" to "mm"
)

private fun unitCode(unit: UnitMatch) = when (unit.multiplier) {
    10.0 -> "ten"
    12.0 -> "dozen"
    else -> codes.getValue(Units.label(unit.suffix))
}

// tokenizeRu сливает составные числа и теряет позиции. Сохраняем исходные
// границы до нормализации, затем проецируем обратно начало каждого токена.
private fun parts(text: String): List<Part> = lexeme.findAll(text).map { m ->
    val word = normalizeRu(m.value)
    Part(m.range.first, m.range.last + 1, symbols[word] ?: word)
}.toList()

fun fragments(text: String, intent: String, today: LocalDate): List<Frag> {
    val raw = parts(text)
    val tokens = tokenizeRu(raw.joinToString(" ") { it.word })
    val starts = mutableListOf<Int>()
    var cursor = 0
    for (token in tokens) {
        val first = token.text.removePrefix("-").substringBefore(' ')
        while (cursor < raw.size && raw[cursor].word != first) cursor++
        if (cursor >= raw.size) return emptyList() // Не отдаём фрагмент с сомнительными координатами.
        val sign = raw.getOrNull(cursor - 1)?.word
        val signed = token.isNumber && (sign == "+" || token.text.startsWith("-") &&
            sign in setOf("минус", "-", "−", "–", "—"))
        starts += if (signed) cursor - 1 else cursor
        cursor += token.text.count { it == ' ' } + 1
    }
    starts += raw.size
    fun span(i: Int, j: Int, kind: String, value: String): Frag {
        var last = starts[j + 1] - 1
        while (last > starts[j] && raw[last].word in setOf("+", "-", "−", "–", "—")) last--
        return Frag(raw[starts[i]].start, raw[last].end, kind, value)
    }

    val result = mutableListOf<Frag>()
    val occupied = mutableSetOf<Int>()
    // Сначала исключаем даты из кандидатов количества и цены.
    var offset = 0
    while (offset < tokens.size) {
        val tail = tokens.subList(offset, tokens.size)
        val found = if (intent == "QUERY") {
            RuDates.extractPeriod(tail, today)?.let {
                val p = it.value
                Found(if (p.begin == p.end) p.begin.toString() else "${p.begin}/${p.end}", it.used)
            }
        } else RuDates.extractDate(tail, today)?.let { Found(it.value.toString(), it.used) }
        if (found == null) break
        var i = found.used.min() + offset
        var j = found.used.max() + offset
        if (tokens[i].text in setOf("за", "на", "в", "с") && i < j) i++
        if (tokens.getOrNull(j + 1)?.text in setOf("года", "г") &&
            tokens[j].number?.toInt() in 2000..2100) j++
        if (tokens[i].text !in setOf("всего", "вообще")) {
            result += span(i, j, "DATE", found.value)
            occupied += i..j
        }
        offset = j + 1
    }
    for ((i, token) in tokens.withIndex()) {
        if (i in occupied) continue
        val n = token.number
        if (n != null && n.isFinite()) {
            val money = tokens.getOrNull(i + 1)?.text?.let(Units::isCurrencyWord) == true
            result += span(i, if (money) i + 1 else i, if (money) "MONEY" else "NUM",
                n.toBigDecimal().stripTrailingZeros().toPlainString())
            continue
        }
        val unit = Units.unit(token.text, true)
        if (unit != null) {
            result += span(i, i, "UNIT", unitCode(unit))
        } else if (token.text.startsWith("пол")) {
            val suffix = Units.unit(token.text.drop(3), true) ?: continue
            val both = span(i, i, "UNIT", unitCode(suffix))
            result += Frag(both.start, both.start + 3, "NUM", "0.5")
            result += both.copy(start = both.start + 3)
        }
    }
    return result.sortedBy { it.start }
}

private val rateBefore = Regex("""(?:^|\s)за\s+\p{L}+\s*$""")
private val totalPrefix = Regex("""(?:^|\s)(?:за|на|итог|итого|всего|стоим\p{L}*|сумм\p{L}*|общ\p{L}*)$""")
private val pricePrefix = Regex("""(?:^|\s)(?:по|цен\p{L}*)$""")
private val totalSuffix = Regex("""^(?:всего|итого|за все)(?:\s|$)""")

// Отдельный базовый вариант по признакам SlotExtractor.money и quantity.
// В отличие от команды, каждый фрагмент получает собственную роль.
fun rules(text: String, intent: String, fs: List<Frag>): List<String> = fs.mapIndexed { i, f ->
    val before = normalizeRu(text.substring(0, f.start)).trimEnd(':', ',', ' ')
    val after = normalizeRu(text.substring(f.end)).trimStart('.', ',', ' ')
    val prev = fs.getOrNull(i - 1)
    val next = fs.getOrNull(i + 1)
    val gap = next?.let { normalizeRu(text.substring(f.end, it.start)).trimStart('.', ' ') }
    when {
        intent !in setOf("PRODUCTION", "EXPENSE", "SALE", "ANIMAL", "WRITE_OFF", "EDIT",
            "QUERY", "TASK", "EVENT", "NOTE") -> "X"
        f.kind == "DATE" -> if (intent == "QUERY") "H" else "D"
        intent in setOf("TASK", "EVENT", "NOTE") -> "X"
        intent == "QUERY" -> if (f.kind == "UNIT") "U" else "X"
        f.kind == "UNIT" -> if (before.endsWith(" за") || before == "за" || before.endsWith("/")) "R" else "U"
        next?.kind == "UNIT" && gap == "" -> "Q"
        next?.kind == "UNIT" && gap in setOf("за", "/") -> "P"
        prev?.kind == "UNIT" && rateBefore.containsMatchIn(before) -> "P"
        totalSuffix.containsMatchIn(after) -> "T"
        pricePrefix.containsMatchIn(before) -> "P"
        totalPrefix.containsMatchIn(before) || f.kind == "MONEY" -> "T"
        f.kind == "NUM" -> "Q"
        else -> "?"
    }
}

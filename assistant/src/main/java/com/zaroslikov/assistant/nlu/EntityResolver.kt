package com.zaroslikov.assistant.nlu

/** Нечёткое сопоставление слов пользователя с названиями из БД (продукты, животные, покупатели). */
object EntityResolver {
    private val ordinal = Regex(
        """(?:перв|втор|четверт|пят|шест|седьм|восьм|девят|десят|[а-я]+надцат|[а-я]+дцат|сот)""" +
            """(?:ый|ой|ая|ое|ые|ую|ого|ому|ым|ом|ых|ыми|ою)|трет(?:ий|ья|ье|ьи|ью|ьего|ьему|ьим|ьем|ьих|ьими|ьей|ьею)"""
    )

    internal fun isOrdinal(word: String) = ordinal.matches(word)

    /** Номер филиала и буква — обязательные части имени, а не бонус за сходство. */
    internal fun buyerQualifiers(words: List<String>): List<String> {
        val branch = words.size == 1 || words.any { it.startsWith("магазин") || it.startsWith("филиал") }
        return words.filterIndexed { index, word ->
            branch && isOrdinal(word) || word.length == 1 && word.first().isLetter() &&
                (words.size == 1 || words.getOrNull(index - 1)?.let {
                    IntentWords.startsWithAny(it, IntentWords.SALE_CONTEXT)
                } == true)
        }
    }

    internal fun matchesQualifiers(qualifiers: List<String>, buyer: String): Boolean {
        val parts = normalizeRu(buyer).split(Regex("[,\\s-]+"))
        return qualifiers.all { word -> parts.any { part ->
            if (word.length == 1) part == word else isOrdinal(part) && wordScore(word, part) >= 0.75
        } }
    }

    /** Учитываем все слова имени, в том числе уточнение филиала или букву после имени. */
    fun namedBuyers(words: List<String>, buyers: List<String>): List<String> {
        val qualifiers = buyerQualifiers(words)
        val scored = buyers.distinct().filter { matchesQualifiers(qualifiers, it) }.associateWith { buyer ->
            val parts = normalizeRu(buyer).split(Regex("[,\\s-]+"))
            // Слово «покупатель» обозначает роль и не идентифицирует человека.
            parts.count { part ->
                if (IntentWords.startsWithAny(part, IntentWords.SALE_CONTEXT)) return@count false
                words.withIndex().any { (index, word) ->
                    if (part.length == 1) word == part && (words.size == 1 ||
                        words.getOrNull(index - 1)?.let { IntentWords.startsWithAny(it, IntentWords.SALE_CONTEXT) } == true)
                    else part.length >= 3 && wordScore(word, part) >= 0.75
                }
            }
        }
        ParseTrace.current?.rank(scored.map { it.key to it.value.toDouble() }, 1.0)
        val best = scored.values.maxOrNull() ?: return emptyList()
        return if (best == 0) emptyList() else scored.filterValues { it == best }.keys.toList()
    }

    data class Match<T>(val value: T, val score: Double)

    /** Сходство двух слов: 1.0 — совпали, 0.9 — общий стем, 0.75 — одно начинается с другого, ≤0.7 — опечатка. */
    fun wordScore(query: String, candidate: String): Double {
        val q = normalizeRu(query)
        val c = normalizeRu(candidate)
        if (q.isEmpty() || c.isEmpty()) return 0.0
        if (q == c) return 1.0
        val sq = RuStemmer.stem(q)
        val sc = RuStemmer.stem(c)
        if (sq == sc && sq.length >= 3) return 0.9
        val minStem = minOf(sq.length, sc.length)
        if (minStem >= 4 && (sq.startsWith(sc) || sc.startsWith(sq))) return 0.75
        if (minStem >= 5 && levenshtein(sq, sc) <= 1) return 0.7
        if (minOf(q.length, c.length) >= 6 && levenshtein(q, c) <= 2) return 0.6
        return 0.0
    }

    /**
     * Сходство набора слов запроса с названием из нескольких слов: среднее лучших совпадений
     * по словам запроса; каждое лишнее слово кандидата снижает оценку, чтобы «молоко» предпочиталось
     * «козьему молоку», когда сказано просто «молока».
     */
    fun phraseScore(queryWords: List<String>, candidate: String): Double {
        val candidateWords = normalizeRu(candidate).split(Regex("""[\s\-]+""")).filter { it.isNotBlank() }
        if (queryWords.isEmpty() || candidateWords.isEmpty()) return 0.0
        val perWord = queryWords.map { q -> candidateWords.maxOf { c -> wordScore(q, c) } }
        if (perWord.any { it < 0.6 }) return 0.0
        val base = perWord.average()
        val extra = (candidateWords.size - queryWords.size).coerceAtLeast(0)
        return (base - extra * 0.1).coerceAtLeast(0.0)
    }

    /** Равные варианты сохраняем для уточнения, порядок строк в БД ничего не решает. */
    fun <T> leaders(queryWords: List<String>, candidates: List<T>, threshold: Double, name: (T) -> String): List<Match<T>> {
        val matches = candidates.distinct().map { Match(it, phraseScore(queryWords, name(it))) }
        ParseTrace.current?.rank(matches.map { it.value.toString() to it.score }, threshold)
        val score = matches.maxOfOrNull { it.score } ?: return emptyList()
        return matches.filter { it.score >= threshold && it.score == score }
    }

    fun <T> best(queryWords: List<String>, candidates: List<T>, threshold: Double, name: (T) -> String): Match<T>? =
        leaders(queryWords, candidates, threshold, name).singleOrNull()

    fun <T> bestWord(query: String, candidates: List<T>, threshold: Double, name: (T) -> String): Match<T>? =
        best(listOf(query), candidates, threshold, name)
}

package com.zaroslikov.assistant.nlu

/**
 * Позиции в исходной строке (индексы UTF-16) сопровождают подстановки до разбиения
 * на слова. Все символы подставленного «руб» ссылаются на один исходный знак ₽.
 */
internal class TokenSource(text: String, track: Boolean) {
    var value = normalizeRu(text)
        private set
    private var offsets: List<IntRange>? = if (!track) null else buildList {
        val start = text.indexOfFirst { !it.isWhitespace() }
        text.trim().forEachIndexed { index, c ->
            val position = start + index
            repeat(c.lowercase().length) { add(position..position) }
        }
    }

    fun sourceRange(range: IntRange): IntRange {
        val map = checkNotNull(offsets)
        return map[range.first].first..map[range.last].last
    }

    fun replace(from: String, to: String): TokenSource {
        if (from !in value) return this
        if (offsets == null) return apply { value = value.replace(from, to) }
        return replace(Regex.fromLiteral(from), to)
    }

    fun replace(pattern: Regex, to: String) = replace(pattern) { to }

    fun replace(pattern: Regex, transform: (MatchResult) -> String): TokenSource {
        val previous = offsets
        val positions = previous?.let { ArrayList<IntRange>(it.size) }
        var cursor = 0
        value = pattern.replace(value) { match ->
            val replacement = transform(match)
            if (previous != null && positions != null) {
                positions.addAll(previous.subList(cursor, match.range.first))
                val range = sourceRange(match.range)
                repeat(replacement.length) { positions.add(range) }
                cursor = match.range.last + 1
            }
            replacement
        }
        if (previous != null && positions != null) {
            positions.addAll(previous.subList(cursor, previous.size))
            offsets = positions
        }
        return this
    }
}

package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.enums.WarehouseCard

internal enum class WarehouseCardSize(val code: String, val rows: Int) {
    SMALL("small", 1),
    MEDIUM("medium", 2),
    LARGE("large", 2);

    fun next(): WarehouseCardSize = when (this) {
        SMALL -> MEDIUM
        MEDIUM -> LARGE
        LARGE -> SMALL
    }
}

private val WarehouseCard.defaultSize: WarehouseCardSize
    get() = when (this) {
        WarehouseCard.CALENDAR -> WarehouseCardSize.LARGE
        WarehouseCard.NOTES, WarehouseCard.TASKS -> WarehouseCardSize.SMALL
        else -> WarehouseCardSize.MEDIUM
    }

internal data class WarehouseCardColumns(
    val left: List<WarehouseCard> = emptyList(),
    val right: List<WarehouseCard> = emptyList(),
) {
    operator fun get(column: Int): List<WarehouseCard> = when (column) {
        0 -> left
        1 -> right
        else -> error("Неизвестная колонка: $column")
    }

    fun replacing(column: Int, cards: List<WarehouseCard>): WarehouseCardColumns =
        if (column == 0) copy(left = cards) else copy(right = cards)

    fun take(leftIndex: Int, rightIndex: Int): WarehouseCardColumns =
        WarehouseCardColumns(left.take(leftIndex), right.take(rightIndex))

    fun drop(leftIndex: Int, rightIndex: Int): WarehouseCardColumns =
        WarehouseCardColumns(left.drop(leftIndex), right.drop(rightIndex))

    operator fun plus(other: WarehouseCardColumns): WarehouseCardColumns =
        WarehouseCardColumns(left + other.left, right + other.right)
}

internal sealed interface WarehouseCardDrop {
    // Индексы указывают на позиции вставки до удаления исходной карточки.
    data class Column(
        val section: Int,
        val column: Int,
        val index: Int,
        val otherIndex: Int = index,
    ) : WarehouseCardDrop

    data class Wide(val card: WarehouseCard, val below: Boolean) : WarehouseCardDrop
}

@ConsistentCopyVisibility
internal data class WarehouseCardLayout private constructor(
    val sections: List<WarehouseCardColumns>,
    // Между соседними широкими карточками остаётся пустая секция для вставки.
    val wideCards: List<WarehouseCard>,
    private val sizes: Map<WarehouseCard, WarehouseCardSize>,
) {
    fun sizeOf(card: WarehouseCard): WarehouseCardSize = sizes[card] ?: card.defaultSize

    val cards: List<WarehouseCard>
        get() = buildList {
            for ((index, section) in sections.withIndex()) {
                addAll(readingOrder(section))
                wideCards.getOrNull(index)?.let { add(it) }
            }
        }

    // Две маленькие карточки могут находиться напротив одной средней.
    private fun readingOrder(columns: WarehouseCardColumns): List<WarehouseCard> = buildList {
        val indices = IntArray(2)
        val heights = IntArray(2)
        repeat(columns.left.size + columns.right.size) {
            val column = when {
                indices[0] == columns.left.size -> 1
                indices[1] == columns.right.size -> 0
                heights[0] <= heights[1] -> 0
                else -> 1
            }
            val card = columns[column][indices[column]++]
            add(card)
            heights[column] += sizeOf(card).rows
        }
    }

    private fun shorterColumn(columns: WarehouseCardColumns): Int =
        if (columns.left.sumOf { sizeOf(it).rows } <= columns.right.sumOf { sizeOf(it).rows }) 0 else 1

    private fun balanced(cards: List<WarehouseCard>): WarehouseCardColumns =
        cards.fold(WarehouseCardColumns()) { columns, card ->
            val column = shorterColumn(columns)
            columns.replacing(column, columns[column] + card)
        }

    private fun withSize(card: WarehouseCard, size: WarehouseCardSize): WarehouseCardLayout =
        copy(sizes = if (size == card.defaultSize) sizes - card else sizes + (card to size))

    fun resize(card: WarehouseCard): WarehouseCardLayout {
        val next = sizeOf(card).next()
        val updated = withSize(card, next)
        val wideIndex = wideCards.indexOf(card)
        if (wideIndex >= 0) {
            val joined = readingOrder(sections[wideIndex]) + card + readingOrder(sections[wideIndex + 1])
            return updated.removeWide(wideIndex, updated.balanced(joined))
        }
        val index = locationOf(card)?.section ?: return this
        val ordered = readingOrder(sections[index])
        if (next == WarehouseCardSize.LARGE) {
            val split = ordered.indexOf(card)
            return updated.insertWide(index, card, balanced(ordered.take(split)), balanced(ordered.drop(split + 1)))
        }
        return updated.copy(sections = sections.toMutableList().apply { set(index, updated.balanced(ordered)) })
    }

    fun toCodes(): List<String> = buildList {
        addAll(cards.map(WarehouseCard::code))
        add(COLUMNS_MARKER)
        for (section in sections) {
            addAll(section.right.map { RIGHT_PREFIX + it.code })
        }
        for (card in WarehouseCard.entries) {
            val size = sizes[card] ?: continue
            add("$SIZE_PREFIX${card.code}:${size.code}")
        }
    }

    fun hide(card: WarehouseCard): WarehouseCardLayout {
        val index = wideCards.indexOf(card)
        if (index >= 0) return removeWide(index, sections[index] + sections[index + 1])
        val source = locationOf(card) ?: return this
        return editColumn(source) { it.removeAt(source.index) }
    }

    fun add(card: WarehouseCard, size: WarehouseCardSize): WarehouseCardLayout {
        if (card in cards) return this
        val updated = withSize(card, size)
        if (size != WarehouseCardSize.LARGE) return updated.appendToShorterColumn(card)

        // Широкие виджеты идут перед первой парой колонок, календарь — в самом верху.
        val index = if (card == WarehouseCard.CALENDAR) 0 else {
            sections.indexOfFirst { it.left.isNotEmpty() || it.right.isNotEmpty() }
                .let { if (it < 0) sections.lastIndex else it }
        }
        return updated.insertWide(index, card, WarehouseCardColumns(), sections[index])
    }

    fun restore(card: WarehouseCard): WarehouseCardLayout {
        if (card in cards) return this
        if (sizeOf(card) == WarehouseCardSize.LARGE) {
            return copy(sections = sections + WarehouseCardColumns(), wideCards = wideCards + card)
        }
        return appendToShorterColumn(card)
    }

    private fun appendToShorterColumn(card: WarehouseCard): WarehouseCardLayout {
        val last = sections.last()
        val column = shorterColumn(last)
        val target = WarehouseCardDrop.Column(sections.lastIndex, column, last[column].size)
        return editColumn(target) { it.add(card) }
    }

    fun move(card: WarehouseCard, target: WarehouseCardDrop): WarehouseCardLayout {
        val source = locationOf(card)
        val destination = when (target) {
            is WarehouseCardDrop.Column -> target
            is WarehouseCardDrop.Wide -> {
                val divider = wideCards.indexOf(target.card)
                if (divider < 0 || target.card == card) return this
                val section = if (target.below) divider + 1 else divider
                val column = source?.column ?: 0
                val columns = sections[section]
                if (target.below) WarehouseCardDrop.Column(section, column, 0)
                else WarehouseCardDrop.Column(section, column, columns[column].size, columns[1 - column].size)
            }
        }
        if (source == null) return moveWide(card, destination)
        val columns = sections.getOrNull(destination.section) ?: return this
        if (destination.column !in 0..1 || destination.index !in 0..columns[destination.column].size) return this
        val sameColumn = destination.section == source.section && destination.column == source.column
        val index = if (sameColumn && destination.index > source.index) destination.index - 1 else destination.index
        if (sameColumn && index == source.index) return this
        return hide(card).editColumn(destination) { it.add(index, card) }
    }

    fun adjacentDrop(card: WarehouseCard, direction: Int): WarehouseCardDrop? {
        if (direction != -1 && direction != 1) return null
        val wideIndex = wideCards.indexOf(card)
        if (wideIndex >= 0) {
            val section = if (direction < 0) wideIndex else wideIndex + 1
            val columns = sections[section]
            if (columns.left.isEmpty() && columns.right.isEmpty()) {
                return wideCards.getOrNull(wideIndex + direction)?.let {
                    WarehouseCardDrop.Wide(it, below = direction > 0)
                }
            }
            val leftIndex = if (direction < 0) (columns.left.size - 1).coerceAtLeast(0) else 1
            val rightIndex = if (direction < 0) (columns.right.size - 1).coerceAtLeast(0) else 1
            return WarehouseCardDrop.Column(section, 0, leftIndex, rightIndex)
        }
        val source = locationOf(card) ?: return null
        val size = sections[source.section][source.column].size
        if (source.index + direction in 0 until size) {
            val index = if (direction < 0) source.index - 1 else source.index + 2
            return WarehouseCardDrop.Column(source.section, source.column, index)
        }
        val divider = if (direction < 0) source.section - 1 else source.section
        return wideCards.getOrNull(divider)?.let { WarehouseCardDrop.Wide(it, below = direction > 0) }
    }

    private fun moveWide(card: WarehouseCard, target: WarehouseCardDrop.Column): WarehouseCardLayout {
        val index = wideCards.indexOf(card)
        val columns = sections.getOrNull(target.section) ?: return this
        if (index < 0 || target.column !in 0..1) return this
        val leftIndex = (if (target.column == 0) target.index else target.otherIndex).coerceIn(0, columns.left.size)
        val rightIndex = (if (target.column == 1) target.index else target.otherIndex).coerceIn(0, columns.right.size)
        val before = columns.take(leftIndex, rightIndex)
        val after = columns.drop(leftIndex, rightIndex)
        // Разрезаем колонки по исходным координатам до объединения секций у старой позиции.
        val inserted = insertWide(target.section, card, before, after)
        val old = if (target.section <= index) index + 1 else index
        return inserted.removeWide(old, inserted.sections[old] + inserted.sections[old + 1])
    }

    private fun insertWide(
        index: Int,
        card: WarehouseCard,
        before: WarehouseCardColumns,
        after: WarehouseCardColumns,
    ): WarehouseCardLayout = copy(
        sections = sections.toMutableList().apply {
            set(index, before)
            add(index + 1, after)
        },
        wideCards = wideCards.toMutableList().apply { add(index, card) },
    )

    private fun removeWide(index: Int, joined: WarehouseCardColumns): WarehouseCardLayout = copy(
        sections = sections.toMutableList().apply {
            set(index, joined)
            removeAt(index + 1)
        },
        wideCards = wideCards.toMutableList().apply { removeAt(index) },
    )

    private fun locationOf(card: WarehouseCard): WarehouseCardDrop.Column? {
        for ((section, columns) in sections.withIndex()) {
            for (column in 0..1) {
                val index = columns[column].indexOf(card)
                if (index >= 0) return WarehouseCardDrop.Column(section, column, index)
            }
        }
        return null
    }

    private fun editColumn(
        location: WarehouseCardDrop.Column,
        edit: (MutableList<WarehouseCard>) -> Unit,
    ): WarehouseCardLayout {
        val updated = sections.toMutableList()
        val columns = updated[location.section]
        val cards = columns[location.column].toMutableList().also(edit)
        updated[location.section] = columns.replacing(location.column, cards)
        return copy(sections = updated)
    }

    companion object {
        // Коды карточек сохраняются отдельно, чтобы прежние версии могли прочитать их порядок.
        private const val COLUMNS_MARKER = "@warehouse-columns"
        private const val RIGHT_PREFIX = "@warehouse-right:"
        private const val SIZE_PREFIX = "@warehouse-size:"

        fun fromCodes(codes: List<String>?): WarehouseCardLayout {
            val cards = WarehouseCard.fromCodes(codes)
            val hasColumns = codes?.contains(COLUMNS_MARKER) == true
            val rightCodes = codes.orEmpty().filter { it.startsWith(RIGHT_PREFIX) }
                .map { it.removePrefix(RIGHT_PREFIX) }.toSet()
            val sizes = buildMap {
                for (card in WarehouseCard.entries) {
                    val prefix = "$SIZE_PREFIX${card.code}:"
                    val value = codes?.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix) ?: continue
                    val size = WarehouseCardSize.entries.find { it.code == value } ?: continue
                    if (size != card.defaultSize) put(card, size)
                }
            }

            fun columns(section: List<WarehouseCard>): WarehouseCardColumns {
                val (left, right) = if (hasColumns) {
                    section.partition { it.code !in rightCodes }
                } else {
                    section.filterIndexed { index, _ -> index % 2 == 0 } to
                        section.filterIndexed { index, _ -> index % 2 == 1 }
                }
                return WarehouseCardColumns(left, right)
            }

            val sections = mutableListOf<WarehouseCardColumns>()
            val wideCards = mutableListOf<WarehouseCard>()
            var start = 0
            for ((index, card) in cards.withIndex()) {
                if ((sizes[card] ?: card.defaultSize) != WarehouseCardSize.LARGE) continue
                sections.add(columns(cards.subList(start, index)))
                wideCards.add(card)
                start = index + 1
            }
            sections.add(columns(cards.drop(start)))
            return WarehouseCardLayout(sections, wideCards, sizes)
        }
    }
}

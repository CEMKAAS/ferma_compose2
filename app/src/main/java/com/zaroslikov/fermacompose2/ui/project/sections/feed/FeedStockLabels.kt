package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedPlan
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

private val stockSymbols = DecimalFormatSymbols(Locale.ROOT).apply {
    groupingSeparator = '\u00A0'
    decimalSeparator = ','
}

internal fun Double.stockAmount(): String {
    if (!isFinite()) return "—"
    return DecimalFormat("#,##0.#####", stockSymbols).format(toBigDecimal().setScale(5, RoundingMode.HALF_UP))
}

internal fun Long.stockCount(): String = DecimalFormat("#,##0", stockSymbols).format(this)

internal fun Long.stockServings() = "${stockCount()} " + plural("порция", "порции", "порций")

internal fun List<FeedKey>.stockIngredients(): String = when (size) {
    2 -> "${first().title} и ${last().title}"
    3 -> "${first().title}, ${this[1].title} и ${last().title}"
    else -> joinToString { it.title }
}

internal data class StockRecipient(
    val name: String, val heads: Long? = null, val herd: Boolean = false, val pregnant: Boolean = false
) {
    val label: String get() = if (heads == null) name
        else "$name - ${heads.stockCount()} " + heads.plural("голова", "головы", "голов")
}

internal fun FeedBatch.stockRecipients(
    animals: Map<Long, FeedAnimal>, herdSizes: Map<Long, Int>
): List<StockRecipient> {
    val selected = plan?.portions.orEmpty().distinctBy { it.animalId }.map { animals[it.animalId] }
    // Plans store individual IDs even when the entire herd was selected in the editor.
    val herds = selected.filterNotNull().filter { it.herdId != null && !it.herdName.isNullOrBlank() }
        .groupBy { it.herdId }
    return selected.mapNotNull { animal ->
        if (animal == null) return@mapNotNull StockRecipient("Получатель недоступен")
        val members = herds[animal.herdId]
        when {
            members != null && members.size > 1 && members.size == herdSizes[animal.herdId] ->
                if (members.first().id == animal.id) StockRecipient(
                    animal.herdName.orEmpty(), members.sumOf { it.heads.toLong() }, herd = true
                ) else null
            animal.isGroup || animal.heads > 1 -> StockRecipient(animal.name, animal.heads.toLong())
            else -> StockRecipient(animal.name, pregnant = animal.pregnant)
        }
    }
}

internal fun FeedPlan.stockPeriod(): String = when {
    !automatic -> "Вручную"
    weekdays.size == 7 -> "Каждый день"
    weekdays.isNotEmpty() -> "Еженедельно · " + weekdays.sorted().joinToString { weekdaysRu[it - 1] }
    everyDays == 1 -> "Каждый день"
    everyDays == 2 -> "Через день"
    everyDays == 7 -> if (start.isBlank()) "Еженедельно"
        else "Еженедельно · ${weekdaysRu[LocalDate.parse(start).dayOfWeek.value - 1]}"
    else -> {
        val days = everyDays.toLong().stockCount()
        everyDays.toLong().plural("Раз в $days день", "Каждые $days дня", "Каждые $days дней")
    }
}

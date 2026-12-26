package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedEvent
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedStock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun Double.cash() = money().removeSuffix(",00")

internal fun String.displayDate(): String = runCatching {
    LocalDateTime.parse(this).format(DateTimeFormatter.ofPattern("dd.MM.yyyy • HH:mm"))
}.getOrDefault(this)

internal fun String.feedDay(): String {
    val date = runCatching { LocalDate.parse(substringBefore('T')) }.getOrNull() ?: return this
    val day = date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")))
    val today = LocalDate.now()
    return when (date) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        today.plusDays(1) -> "Завтра"
        else -> if (date.year == today.year) day else "$day ${date.year}"
    }
}

internal fun String.feedTime() = substringAfter('T', "").take(5)

internal fun FeedBatch.recipients(animals: Map<Long, FeedAnimal>) =
    plan?.portions.orEmpty().mapNotNull { animals[it.animalId] }

internal fun FeedBatch.recipientsWithoutFeed(
    batches: List<FeedBatch>, animals: Map<Long, FeedAnimal>
): List<FeedAnimal> {
    if (remaining <= 0) return emptyList()
    val affected = plan?.portions.orEmpty().filter { it.quantity > 0 }
        .mapTo(linkedSetOf()) { it.animalId }
    for (other in batches) {
        if (affected.isEmpty()) break
        if (other.id == id || other.remaining <= 0) continue
        for (portion in other.plan?.portions.orEmpty()) {
            if (portion.quantity > 0) affected.remove(portion.animalId)
        }
    }
    return affected.mapNotNull { animals[it] }
}

internal fun List<FeedAnimal>.recipientTitle(): String {
    val herd = firstOrNull()?.herdName
    if (size > 1 && herd != null && all { it.herdId == first().herdId }) return herd
    return joinToString(limit = 3, truncated = "…") { it.name }
}

internal fun FeedBatch.matchesFeed(query: String, animals: Map<Long, FeedAnimal>): Boolean {
    val text = query.trim()
    return name.contains(text, true) || ingredients.any { it.input.key.title.contains(text, true) } ||
        recipients(animals).any { it.name.contains(text, true) || it.herdName.orEmpty().contains(text, true) }
}

// A repeat recipe can use a different receipt, but the user must choose it in the editor.
internal fun List<FeedStock>.availableIngredients() = mapTo(mutableSetOf()) { it.key.copy(sourceId = null) }

internal fun FeedBatch.missingIngredient(available: Set<FeedKey>) =
    ingredients.any { it.input.key.copy(sourceId = null) !in available }

// Start at the actual next slot. Older plans store daily amounts as recipient weights.
private fun FeedBatch.servings(): List<Double> {
    val p = plan ?: return emptyList()
    if (!p.automatic) return listOf(p.portions.sumOf { it.quantity.toBigDecimal() }.toDouble()).filter { it > 0 }
    val slots = p.slots.sortedBy { it.time }
    val start = slots.indexOfFirst { it.time == next?.feedTime() }.coerceAtLeast(0)
    return (slots.drop(start) + slots.take(start)).map { it.quantity }
}

internal fun FeedBatch.servingSize() = servings().firstOrNull() ?: 0.0

internal fun FeedBatch.servingNorm(event: FeedEvent): Double? {
    val p = plan ?: return null
    val time = event.planned?.feedTime()
    if (!p.automatic) return servingSize().takeIf { time == null && it > 0 }
    if (time != null) return p.slots.firstOrNull { it.time == time }?.quantity
    return p.slots.map { it.quantity }.distinct().singleOrNull()
}

internal fun FeedBatch.shortOnFeed() = remaining + 1e-10 < servingSize()

internal fun FeedBatch.fullServings(): Long? {
    val amounts = servings()
    if (amounts.isEmpty() || amounts.any { !it.isFinite() || it <= 0.0 }) return null
    val cycle = amounts.sumOf { it.toBigDecimal() }
    // Match the tolerance used when actually debiting the last serving.
    val available = remaining.toBigDecimal() + 1e-10.toBigDecimal()
    val (cycles, rest) = available.divideAndRemainder(cycle)
    var left = rest
    val extra = amounts.takeWhile {
        left -= it.toBigDecimal()
        left.signum() >= 0
    }.size
    return (cycles * amounts.size.toBigDecimal() + extra.toBigDecimal())
        .coerceAtMost(Long.MAX_VALUE.toBigDecimal()).toLong()
}

internal fun Long.plural(one: String, few: String, many: String) = when {
    this % 100 in 11L..14L -> many
    this % 10 == 1L -> one
    this % 10 in 2L..4L -> few
    else -> many
}

internal fun Long.servingLabel() = "$this " + plural("порция", "порции", "порций")

internal data class FeedHistoryRow(val batch: FeedBatch, val event: FeedEvent?) {
    val timestamp = event?.planned ?: event?.actual ?: batch.created
}

internal fun feedHistory(batches: List<FeedBatch>, search: String): List<FeedHistoryRow> {
    val text = search.trim()
    return buildList {
        for (batch in batches) {
            val matches = batch.name.contains(text, true) ||
                batch.ingredients.any { it.input.key.title.contains(text, true) }
            if (matches) add(FeedHistoryRow(batch, null))
            for (event in batch.events) {
                if (matches || event.shares.any { it.name.contains(text, true) }) add(FeedHistoryRow(batch, event))
            }
        }
    }.sortedByDescending { it.timestamp }
}

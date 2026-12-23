package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*

/** Fill the single missing share, or adjust the last one while keeping earlier entries intact. */
internal fun FeedSplit<FeedKey>.completeShares(): FeedSplit<FeedKey>? {
    if (!percent || fields.size < 2) return null
    val target = fields.filterValues { it.number() == 0.0 }.keys.singleOrNull() ?: fields.keys.last()
    val remaining = 100.toBigDecimal() - fields.filterKeys { it != target }.values.sumOf { it.number().toBigDecimal() }
    if (remaining.signum() <= 0) return null
    return edit(target, remaining.toDouble().percentText()).takeIf { it.valid() }
}

internal fun FeedRecipe.previewBatch(name: String, inputs: List<FeedInput>, currency: Suffix): FeedBatch {
    val byKey = inputs.associateBy { it.key }
    return FeedBatch(
        id = 0, name = name.trim(), quantity = quantity, suffix = suffix, cost = cost, currency = currency,
        created = "", legacyId = null, plan = null, next = null, warning = null, events = emptyList(),
        ingredients = parts.map { part ->
            FeedIngredient(byKey.getValue(part.key).copy(amount = part.amount), part.quantity, part.cost)
        }
    )
}

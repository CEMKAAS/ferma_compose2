package com.zaroslikov.fermacompose2.ui.project.finance.analysis

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedShare
import com.zaroslikov.domain.repository.FeedState

internal data class AnimalFeedLine(
    val date: String, val name: String, val unit: Suffix, val currency: Suffix, val share: FeedShare
)

internal fun animalFeedLines(animalIds: Set<Long>, batches: List<FeedBatch>) = buildList {
    for (batch in batches) for (event in batch.events) for (share in event.shares) {
        if (share.animalId in animalIds)
            add(AnimalFeedLine(event.planned ?: event.actual, batch.name, batch.suffix, batch.currency, share))
    }
}.sortedByDescending { it.date }

data class FeedCostTotal(val cost: Double, val charged: Double)

// Стоимость рациона включает уже распределённые покупки, новые начисления — только их остаток.
internal fun feedCharges(feed: FeedState, start: String, end: String): Map<Long, Map<Suffix, FeedCostTotal>> {
    val result = mutableMapOf<Long, MutableMap<Suffix, FeedCostTotal>>()
    for (batch in feed.batches) {
        for (event in batch.events) {
            if (event.disposal || (event.planned ?: event.actual).take(10) !in start..end) continue
            for (share in event.shares) {
                val totals = result.getOrPut(share.animalId) { mutableMapOf() }
                val previous = totals.getOrDefault(batch.currency, FeedCostTotal(0.0, 0.0))
                totals[batch.currency] = FeedCostTotal(
                    cost = previous.cost + share.cost,
                    charged = previous.charged + share.charged,
                )
            }
        }
    }
    return result
}

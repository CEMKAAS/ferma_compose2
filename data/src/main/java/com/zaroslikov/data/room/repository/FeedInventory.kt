package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*

internal suspend fun FeedDao.animals(project: Long) =
    recipients(project).filter { it.heads > 0 }.map {
        FeedAnimal(it.id, it.name, it.heads,
            it.daily.coerceAtLeast(0.0) * (FeedMath.kg(it.suffix) ?: 0.0) * it.heads,
            it.herdId, it.herdName, it.type, it.isGroup,
            breed = it.breed?.takeIf(String::isNotBlank),
            sex = if (it.isGroup) null else it.sex,
            imagePath = it.imagePath?.takeIf(String::isNotBlank),
            currentIcon = it.currentIcon, foodDay = it.daily, foodDaySuffix = it.suffix)
    }

private fun Suffix.base() = when (this) {
    Suffix.GRAM, Suffix.TONS -> Suffix.KILOGRAM
    Suffix.MILLILITRES, Suffix.CUBIC_METERS -> Suffix.LITERS
    Suffix.MILLIMETERS, Suffix.CENTIMETERS -> Suffix.METERS
    else -> this
}

private fun Suffix.shift() = when (this) {
    Suffix.GRAM, Suffix.MILLILITRES, Suffix.MILLIMETERS -> -3
    Suffix.TONS, Suffix.CUBIC_METERS -> 3
    Suffix.CENTIMETERS -> -2
    else -> 0
}

private fun Double.convert(from: Suffix, to: Suffix) =
    toBigDecimal().scaleByPowerOfTen(from.shift() - to.shift()).toDouble()

// Earlier feed transfers are pinned to specific receipts. Only unlinked sales and
// write-offs consume the remaining receipt balances in chronological order.
internal suspend fun FeedDao.inventory(
    project: Long, components: List<FeedIngredientTable>, editing: FeedBatchTable? = null
): List<FeedStock> {
    val reserved = components.filter { it.writeOffId != null }.groupBy { it.origin to it.sourceId }
    val original = if (editing == null) emptyMap() else components.filter { it.batchId == editing.id }
        .groupBy { FeedKey(it.title, it.origin, it.suffix.base()) }
    val sold = otherUsage(project).groupBy { FeedKey(it.title, it.origin, it.suffix.base()) }
    val incoming = receipts(project, editing?.legacyId).groupBy { FeedKey(it.title, it.origin, it.suffix.base()) }
    return incoming.mapNotNull { (family, rows) ->
        // A later receipt in another unit must not invalidate an existing recipe.
        val saved = original[family].orEmpty()
        val unit = saved.firstOrNull()?.suffix
            ?: rows.first().suffix.takeIf { u -> rows.all { it.suffix == u } } ?: family.suffix
        val key = family.copy(suffix = unit)
        var used = sold[family].orEmpty().sumOf { it.amount.convert(it.suffix, unit) }
        val free = rows.mapNotNull lot@{ row ->
            if (row.amount <= 0.0 || !row.amount.isFinite()) return@lot null
            val taken = reserved[row.origin to row.id].orEmpty()
            val amount = row.amount.convert(row.suffix, unit)
            val available = amount - taken.sumOf { it.amount.convert(it.suffix, unit) }
            val other = minOf(used, available.coerceAtLeast(0.0))
            used -= other
            val left = available - other
            if (left < 1e-10) return@lot null
            val cost = (row.cost - taken.sumOf { it.cost } -
                FeedMath.proportion(row.cost, other, amount)).coerceAtLeast(0.0)
            val allocated = FeedMath.proportion(cost, row.allocatedPercent.coerceIn(0.0, 100.0), 100.0)
            FeedLot(row.id, left, cost, allocated, row.currency)
        }
        // Unlinked sales consume only free stock. Reuse this batch's pinned lots first,
        // without exposing them to a later sale or charging a newer purchase price.
        val pinned = saved.mapNotNull { part ->
            if (part.writeOffId == null || part.sourceId == null) null
            else FeedLot(part.sourceId, part.amount.convert(part.suffix, unit), part.cost, part.allocated, editing?.currency)
        }
        val lots = pinned + free
        if (lots.isEmpty()) null else FeedStock(key, lots.sumOf { it.amount }, lots)
    }.sortedBy { it.key.title }
}

internal fun FeedIngredientTable.input(batchUnit: Suffix): FeedInput {
    val weight = if (FeedMath.kg(suffix) == null && FeedMath.kg(batchUnit) != null)
        quantity / amount else null
    return FeedInput(FeedKey(title, origin, suffix), amount, weight)
}

internal suspend fun FeedDao.state(project: Long): FeedState {
    val ingredients = ingredients(project)
    val components = ingredients.groupBy { it.batchId }
    val plans = plans(project).associateBy { it.batchId }
    val events = consumptions(project).groupBy { it.batchId }
    val shares = shares(project).groupBy { it.consumptionId }
    val batches = batches(project).map { batch ->
        val plan = plans[batch.id]
        FeedBatch(batch.id, batch.name, batch.quantity, batch.suffix, batch.cost,
            batch.currency, batch.created, batch.legacyId,
            components[batch.id].orEmpty().map {
                FeedIngredient(it.input(batch.suffix), it.quantity, it.cost)
            },
            plan?.let { FeedCodec.decode(it.payload) }, plan?.next, plan?.warning,
            events[batch.id].orEmpty().map { event ->
                FeedEvent(event.actual, event.planned, event.quantity, event.cost, event.disposal,
                    shares[event.id].orEmpty().map {
                        FeedShare(it.animalId, it.name, it.heads, it.quantity, it.cost, it.charged)
                    }, event.id)
            }
        )
    }
    return FeedState(batches, inventory(project, ingredients), animals(project))
}

package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.dao.FeedReceipt
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import java.time.DateTimeException
import java.time.LocalDate

internal suspend fun FeedDao.animals(project: Long) =
    recipients(project).filter { it.heads > 0 }.map {
        FeedAnimal(it.id, it.name, it.heads,
            it.daily.coerceAtLeast(0.0) * (FeedMath.kg(it.suffix) ?: 0.0) * it.heads,
            it.herdId, it.herdName, it.type, it.isGroup,
            breed = it.breed?.takeIf(String::isNotBlank),
            sex = if (it.isGroup) null else it.sex,
            imagePath = it.imagePath?.takeIf(String::isNotBlank),
            currentIcon = it.currentIcon, foodDay = it.daily, foodDaySuffix = it.suffix,
            pregnant = it.pregnant)
    }

internal fun Suffix.feedBase() = when (this) {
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

internal fun Double.inFeedUnit(from: Suffix, to: Suffix) =
    toBigDecimal().scaleByPowerOfTen(from.shift() - to.shift()).toDouble()

private fun FeedReceipt.purchaseDate(): LocalDate? = try {
    LocalDate.of(year, month, day)
} catch (_: DateTimeException) {
    null
}

// Reservations are pinned to a receipt even before a write-off exists. Only unrelated sales
// and write-offs spend the free balance in chronological order across compatible units.
internal suspend fun FeedDao.inventory(
    project: Long, components: List<FeedIngredientTable>, editing: FeedBatchTable? = null
): List<FeedStock> {
    // An imported legacy purchase is hidden by receipts() except when editing it, at which
    // point the original purchase is made available in full by releaseLegacyPurchase().
    val reserved = components.filterNot { editing?.legacyId != null && it.batchId == editing.id }
        .groupBy { it.origin to it.sourceId }
    val ownUnits = components.filter { it.batchId == editing?.id && it.origin == ProductOrigin.ADD }
        .associate { (it.title to it.suffix.feedBase()) to it.suffix }
    val sold = otherUsage(project).groupBy { FeedKey(it.title, it.origin, it.suffix.feedBase()) }
    val incoming = receipts(project, editing?.legacyId).groupBy { FeedKey(it.title, it.origin, it.suffix.feedBase()) }
    val stock = mutableListOf<FeedStock>()
    for ((family, rows) in incoming) {
        val bought = family.origin == ProductOrigin.EXPENSES
        val ownUnit = ownUnits[family.title to family.suffix]
            ?: rows.first().suffix.takeIf { u -> rows.all { it.suffix == u } } ?: family.suffix
        val savedOwn = mutableListOf<FeedLot>()
        val freeOwn = mutableListOf<FeedLot>()
        var used = sold[family].orEmpty().sumOf { it.amount.inFeedUnit(it.suffix, family.suffix) }
        for (row in rows) {
            if (row.amount <= 0.0 || !row.amount.isFinite()) continue
            val taken = reserved[row.origin to row.id].orEmpty()
            val saved = taken.filter { it.batchId == editing?.id }
            val unit = if (bought) saved.firstOrNull()?.suffix ?: row.suffix else ownUnit
            val date = if (bought) row.purchaseDate() else null
            val amount = row.amount.inFeedUnit(row.suffix, unit)
            val available = amount - taken.sumOf { it.amount.inFeedUnit(it.suffix, unit) }
            val other = minOf(used.inFeedUnit(family.suffix, unit), available.coerceAtLeast(0.0))
            used = (used - other.inFeedUnit(unit, family.suffix)).coerceAtLeast(0.0)
            val lots = if (bought) mutableListOf<FeedLot>() else freeOwn
            val pinned = if (bought) lots else savedOwn
            for (part in saved) {
                pinned += FeedLot(row.id, part.amount.inFeedUnit(part.suffix, unit), part.cost, part.allocated, editing?.currency, date)
            }
            val left = available - other
            if (left >= 1e-10) {
                val cost = (row.cost - taken.sumOf { it.cost } -
                    FeedMath.proportion(row.cost, other, amount)).coerceAtLeast(0.0)
                val allocated = FeedMath.proportion(cost, row.allocatedPercent.coerceIn(0.0, 100.0), 100.0)
                lots += FeedLot(row.id, left, cost, allocated, row.currency, date)
            }
            if (bought && lots.isNotEmpty()) {
                stock += FeedStock(family.copy(suffix = unit, sourceId = row.id), lots.sumOf { it.amount }, lots)
            }
        }
        if (savedOwn.isNotEmpty() || freeOwn.isNotEmpty()) {
            val ownLots = savedOwn + freeOwn
            stock += FeedStock(family.copy(suffix = ownUnit), ownLots.sumOf { it.amount }, ownLots)
        }
    }
    return stock.sortedBy { it.key.title }
}

internal fun FeedIngredientTable.input(batchUnit: Suffix): FeedInput {
    val weight = if (FeedMath.kg(suffix) == null && FeedMath.kg(batchUnit) != null)
        quantity / amount else null
    return FeedInput(FeedKey(title, origin, suffix, sourceId.takeIf { origin == ProductOrigin.EXPENSES }), amount, weight)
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

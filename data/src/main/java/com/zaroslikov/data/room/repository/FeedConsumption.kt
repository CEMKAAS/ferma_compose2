package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.table.ferma.*
import com.zaroslikov.domain.repository.*
import java.time.LocalDateTime
import kotlin.math.abs

internal class FeedRefusal(message: String) : IllegalArgumentException(message)

internal suspend fun FeedDao.validateRecipients(
    batch: FeedBatchTable, portions: List<FeedPortion>, historical: Set<Long> = emptySet()
): Map<Long, FeedAnimal> {
    val recipients = animals(batch.projectId).associateBy { it.id }
    if (portions.isEmpty() || portions.any { it.animalId !in recipients && it.animalId !in historical })
        throw FeedRefusal("Проверьте получателей. Животное удалено, в архиве или группа пуста")
    if (portions.distinctBy { it.animalId }.size != portions.size)
        throw FeedRefusal("Животное выбрано дважды")
    if (portions.any { !it.quantity.isFinite() || it.quantity <= 0.0 })
        throw FeedRefusal("Все порции должны быть положительными")
    return recipients
}

private suspend fun FeedDao.unchargedCost(batch: FeedBatchTable) =
    (batch.cost - components(batch.id).sumOf { it.allocated }).coerceIn(0.0, batch.cost)

// Deduct amounts already allocated through purchases without reducing the ration's physical value.
private fun FeedBatchTable.priceShares(
    shares: List<FeedShareTable>, amounts: List<Double>, previousCost: Double, uncharged: Double
): List<FeedShareTable> {
    var cumulative = previousCost
    fun charge(value: Double) = if (cost == 0.0) 0.0 else FeedMath.proportion(uncharged, value, cost)
    return shares.mapIndexed { index, share ->
        val before = charge(cumulative)
        cumulative += amounts[index]
        val charged = (charge(cumulative).toBigDecimal() - before.toBigDecimal()).toDouble()
        share.copy(cost = amounts[index], charged = charged)
    }
}

private suspend fun FeedDao.servingShares(
    batch: FeedBatchTable, portions: List<FeedPortion>, quantity: Double,
    historical: Map<Long, FeedShareTable> = emptyMap()
): List<FeedShareTable> {
    val recipients = validateRecipients(batch, portions, historical.keys)
    val quantities = FeedMath.split(quantity, portions, 12)
    return portions.mapIndexed { index, portion ->
        val original = historical[portion.animalId]
        if (original != null) original.copy(quantity = quantities[index])
        else {
            val animal = recipients.getValue(portion.animalId)
            FeedShareTable(0, animal.id, animal.name, animal.heads, quantities[index], 0.0, 0.0)
        }
    }
}

// Called only in the enclosing Room transaction. Domain refusals precede all writes.
internal suspend fun FeedDao.consume(
    batch: FeedBatchTable, token: String, actual: LocalDateTime, portions: List<FeedPortion>,
    requested: Double, planned: String? = null, disposal: Boolean = false
): Boolean {
    val used = used(batch.id)
    val left = batch.quantity - used.quantity
    if (processed(batch.id, token)) return left <= 1e-10
    if (!requested.isFinite() || requested <= 0.0) throw FeedRefusal("Укажите количество корма")
    if (left <= 1e-10 || requested > left + 1e-10)
        throw FeedRefusal("Корма на полную порцию не хватает. Уменьшите порцию или приготовьте новую партию")
    val exhausted = abs(requested - left) <= 1e-10
    val quantity = if (exhausted) left else requested
    val cost = FeedMath.proportion((batch.cost - used.cost).coerceAtLeast(0.0), quantity, left)
    val shares = if (disposal) emptyList() else batch.priceShares(
        servingShares(batch, portions, quantity), FeedMath.split(cost, portions, 2), used.cost, unchargedCost(batch)
    )
    val writeOffId = if (!disposal) null else writeOff(WriteOffTable(
        title = batch.name, count = quantity, countSuffix = batch.suffix,
        price = null, priceAll = null, priceSuffix = batch.currency, category = "Утилизация корма",
        productOrigin = null, day = actual.dayOfMonth, month = actual.monthValue,
        year = actual.year, status = false, note = "Утилизация корма", idPT = batch.projectId
    ))
    val eventId = insert(FeedConsumptionTable(batchId = batch.id, token = token, planned = planned,
        actual = actual.toString(), quantity = quantity, cost = cost, disposal = disposal, writeOffId = writeOffId))
    shares.forEach { insert(it.copy(consumptionId = eventId)) }
    if (exhausted) syncFeedWriteOffs(batch)
    if (exhausted && planned == null) plan(batch.id)?.let { savePlan(it.copy(next = null, warning = null)) }
    return exhausted
}

// Keep the receipt links after closure. Warehouse availability always uses these
// links, while the journal records only the part that was actually fed.
internal suspend fun FeedDao.syncFeedWriteOffs(batch: FeedBatchTable) {
    val events = batchEvents(batch.id)
    val closed = batch.quantity - events.sumOf { it.quantity } <= 1e-10
    val served = events.filterNot { it.disposal }.sumOf { it.quantity.toBigDecimal() }
    val hasDisposal = events.any { it.disposal }
    val date = events.lastOrNull()?.let { LocalDateTime.parse(it.planned ?: it.actual) }
    for (part in components(batch.id)) {
        val old = part.writeOffId
        if (!closed || served.signum() == 0 || date == null) {
            if (old != null) {
                linkWriteOff(part.id, null)
                check(deleteDetachedWriteOff(batch.projectId, old) == 1) { "Не удалось снять списание корма" }
            }
            continue
        }
        val amount = FeedMath.servedAmount(part.amount, batch.quantity, served, hasDisposal)
        val movement = WriteOffTable(
            id = old ?: 0, title = part.title, count = amount, countSuffix = part.suffix,
            price = null, priceAll = null, priceSuffix = batch.currency, category = "На корм",
            productOrigin = part.origin, day = date.dayOfMonth, month = date.monthValue,
            year = date.year, status = false, note = "На корм — ${batch.name}", idPT = batch.projectId
        )
        if (old == null) linkWriteOff(part.id, writeOff(movement))
        else check(updateFeedWriteOff(movement) == 1) { "Не удалось обновить списание корма" }
    }
}

// Called in the same transaction as the project check. Keep receipts and schedule tokens in place.
internal suspend fun FeedDao.correctServing(
    batch: FeedBatchTable, eventId: Long, portions: List<FeedPortion>
) {
    val events = batchEvents(batch.id)
    val target = events.firstOrNull { it.id == eventId }
    require(target != null && !target.disposal) { "Выдача не найдена" }
    val available = batch.quantity - events.filter { it.id != eventId }.sumOf { it.quantity }
    val requested = portions.sumOf { it.quantity }
    require(requested.isFinite() && requested > 0) { "Укажите количество корма" }
    require(requested <= available + 1e-10 && available > 0) { "Количество превышает доступный остаток" }
    val exhausted = abs(available - requested) <= 1e-10
    val corrected = if (exhausted) available else requested
    val shares = sharesFrom(batch.id, eventId).groupBy { it.consumptionId }
    val updated = servingShares(batch, portions, corrected, shares[eventId].orEmpty().associateBy { it.animalId })
    reprice(batch, events, shares, unchargedCost(batch), change = ServingChange(eventId, corrected, updated, portions))
    adjustNext(batch, events, abs(available - target.quantity) <= 1e-10, exhausted)
}

private data class ServingChange(
    val eventId: Long, val quantity: Double, val shares: List<FeedShareTable>, val portions: List<FeedPortion>
)

internal suspend fun FeedDao.repriceRecipe(
    batch: FeedBatchTable, previous: FeedBatchTable, previousAllocated: Double
) {
    val events = batchEvents(batch.id)
    if (events.isEmpty()) return
    val used = events.sumOf { it.quantity }
    require(used <= batch.quantity + 1e-10) { "Вес партии меньше уже выданного и утилизированного количества" }
    val shares = sharesFrom(batch.id, events.first().id).groupBy { it.consumptionId }
    val uncharged = unchargedCost(batch)
    val oldUncharged = (previous.cost - previousAllocated).coerceIn(0.0, previous.cost)
    // Compare the uncharged fractions in cents without dividing by a possibly zero cost.
    val oldShare = oldUncharged.toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP) * batch.cost.toBigDecimal()
    val newShare = uncharged.toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP) * previous.cost.toBigDecimal()
    reprice(batch, events, shares, uncharged, allocationChanged = oldShare.compareTo(newShare) != 0)
    adjustNext(batch, events, previous.quantity - used <= 1e-10, batch.quantity - used <= 1e-10)
}

private suspend fun FeedDao.reprice(
    batch: FeedBatchTable, events: List<FeedConsumptionTable>, shares: Map<Long, List<FeedShareTable>>,
    uncharged: Double, allocationChanged: Boolean = false, change: ServingChange? = null
) {
    var used = 0.0
    var spent = 0.0
    var originalSpent = 0.0
    // Rounding at each issue depends on all earlier debits, including disposals.
    for (event in events) {
        val previousCostChanged = spent != originalSpent
        originalSpent += event.cost
        if (change != null && event.id < change.eventId) {
            used += event.quantity
            spent = originalSpent
            continue
        }
        val edit = change?.takeIf { it.eventId == event.id }
        val quantity = edit?.quantity ?: event.quantity
        val cost = FeedMath.proportion((batch.cost - spent).coerceAtLeast(0.0), quantity, batch.quantity - used)
        if (quantity != event.quantity || cost != event.cost)
            updateEvent(event.copy(quantity = quantity, cost = cost))
        // Historical rows are sorted by animal, so recomputing unchanged shares can move a rounding cent.
        if (!event.disposal && (allocationChanged || edit != null || previousCostChanged || cost != event.cost)) {
            val original = shares[event.id].orEmpty()
            require(edit != null || original.isNotEmpty()) { "В выдаче не сохранились получатели" }
            val rows = edit?.shares ?: original
            val amounts = when {
                edit != null -> FeedMath.split(cost, edit.portions, 2)
                cost == event.cost -> original.map { it.cost }
                else -> FeedMath.split(cost, original.map { FeedPortion(it.animalId, it.quantity) }, 2)
            }
            val priced = batch.priceShares(rows, amounts, spent, uncharged)
            if (priced != original) {
                deleteShares(event.id)
                priced.forEach { insert(it.copy(consumptionId = event.id)) }
            }
        }
        used += quantity
        spent += cost
    }
}

private suspend fun FeedDao.adjustNext(
    batch: FeedBatchTable, events: List<FeedConsumptionTable>, wasExhausted: Boolean, exhausted: Boolean
) {
    val saved = plan(batch.id) ?: return
    if (exhausted && saved.next != null) savePlan(saved.copy(next = null))
    else if (!exhausted && saved.next == null && wasExhausted) {
        // A correction can restore stock. Never replay a past slot or resume a paused plan.
        val lastSlot = events.mapNotNull { it.planned }.maxOrNull()?.let(LocalDateTime::parse)
        val now = LocalDateTime.now()
        val next = FeedMath.next(FeedCodec.decode(saved.payload), maxOf(now, lastSlot ?: now))
        if (next != null) savePlan(saved.copy(next = next.toString()))
    }
}

package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedState
import com.zaroslikov.fermacompose2.supportFun.conversation3
import com.zaroslikov.fermacompose2.supportFun.conversation4
import com.zaroslikov.fermacompose2.supportFun.formatDateToString

enum class PurchaseFeedLink { RESERVED, CLOSED }

internal fun List<FeedBatch>.purchaseFeedLinks(): Map<Long, PurchaseFeedLink> = buildMap {
    for (batch in this@purchaseFeedLinks) {
        for (part in batch.ingredients) {
            val key = part.input.key
            if (key.origin != ProductOrigin.EXPENSES) continue
            val id = key.sourceId ?: continue
            if (batch.remaining > 0) put(id, PurchaseFeedLink.RESERVED)
            else if (id !in this) put(id, PurchaseFeedLink.CLOSED)
        }
    }
}

private fun List<FeedBatch>.reservations(origin: ProductOrigin, settings: DomainSettings) =
    asSequence().filter { it.remaining > 0 && it.legacyId == null }.flatMap { it.ingredients }
        .map { it.input }.filter { it.key.origin == origin }
        .groupingBy { it.key.copy(suffix = it.key.suffix.conversation4(settings)) }
        .fold(0.0) { total, part -> total + part.amount.conversation3(part.key.suffix, settings) }

internal fun List<WarehouseItem>.withProductionReservations(
    batches: List<FeedBatch>, settings: DomainSettings
): List<WarehouseItem> {
    val reserved = batches.reservations(ProductOrigin.ADD, settings)
    return map { row -> row.copy(reserved = reserved[FeedKey(row.title, ProductOrigin.ADD, row.suffix)] ?: 0.0) }
}

internal fun calculateWarehousePurchases(
    purchases: List<DomainExpensesTable>,
    feed: FeedState,
    balances: List<WarehouseItem>,
    settings: DomainSettings
): List<WarehouseItem> {
    // The recipe picker already assigns unrelated sales and write-offs to free lots.
    // Reuse it here so each row shows exactly the available quantity and price.
    val stock = feed.stock.filter { it.key.origin == ProductOrigin.EXPENSES }.associateBy { it.key.sourceId }
    val links = feed.batches.purchaseFeedLinks()
    val reserved = feed.batches.reservations(ProductOrigin.EXPENSES, settings)
    val rows = purchases.mapNotNull { purchase ->
        if (purchase.isFood || purchase.animalId != null || purchase.animalCountId != null ||
            purchase.animalVaccinationId != null) return@mapNotNull null
        val source = stock[purchase.id]
        val free = source?.available?.conversation3(source.key.suffix, settings) ?: 0.0
        val link = links[purchase.id]
        val unit = purchase.countSuffix.conversation4(settings)
        WarehouseItem(
            title = purchase.title,
            count = free,
            suffix = unit,
            countOfWarehouse = if (free > 0) CountOfWarehouse.Have else CountOfWarehouse.Zero,
            receipt = WarehouseReceipt(
                purchase.id, formatDateToString(purchase.day, purchase.month, purchase.year),
                source?.lots?.sumOf { it.cost } ?: purchase.priceAll ?: purchase.price, purchase.priceSuffix, link
            ),
            reserved = reserved[FeedKey(purchase.title, ProductOrigin.EXPENSES, unit, purchase.id)] ?: 0.0
        )
    }
    // A negative balance has no receipt. Keep it visible under the nonpositive filter.
    val titles = rows.mapTo(mutableSetOf()) { it.title to it.suffix }
    val adjustments = balances.filter { it.count < -1e-10 || (it.title to it.suffix) !in titles }
    return (rows + adjustments).sortedByDescending { it.count }
}

package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.domain.models.enums.ProductOrigin

// Called inside the reservation transaction. Keep the free receipt's original ordering for
// unrelated FIFO sales. The reserved copy is locked by the same link as a whole receipt.
internal suspend fun AppDatabase.splitFeedPurchases(projectId: Long) {
    val feed = feedDao()
    val purchases = feed.linkedPurchases(projectId)
    if (purchases.isEmpty()) return
    val parts = feed.ingredients(projectId).filter { it.origin == ProductOrigin.EXPENSES }
        .groupBy { it.sourceId }
    for (purchase in purchases) {
        val (free, reserved) = purchase.splitForFeed(parts.getValue(purchase.id)) ?: continue
        val reservedId = expensesDao().insertExpenses(reserved)
        check(reservedId > 0) { "Не удалось зарезервировать покупку" }
        expensesDao().updateExpensesRow(free)
        val shares = feed.legacyShares(purchase.id, projectId)
        for (share in shares) {
            expensesAnimalDao().insertExpensesAnimal(share.copy(id = 0, idExpenses = reservedId))
        }
        feed.relinkPurchase(projectId, purchase.id, reservedId)
    }
}

internal fun ExpensesTable.splitForFeed(parts: List<FeedIngredientTable>): Pair<ExpensesTable, ExpensesTable>? {
    val reserved = parts.sumOf { it.amount.inFeedUnit(it.suffix, countSuffix).toBigDecimal() }
    val rest = count.toBigDecimal() - reserved
    if (rest.toDouble() <= 1e-10) return null
    // The recipe already rounded each lot's cost, including any earlier sales from this
    // receipt. Subtract that exact amount so both rows reproduce the original total.
    val total = (priceAll ?: price).toBigDecimal()
    val cost = parts.sumOf { it.cost.toBigDecimal() }.coerceAtMost(total)
    fun portion(id: Long, quantity: Double, value: Double) = copy(
        id = id, count = quantity,
        price = if (priceAll == null) value else price,
        priceAll = priceAll?.let { value }
    )
    return portion(id, rest.toDouble(), (total - cost).toDouble()) to
        portion(0, reserved.toDouble(), cost.toDouble())
}

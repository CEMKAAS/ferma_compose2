package com.zaroslikov.data.room.dao

import androidx.room.Query
import com.zaroslikov.data.room.dto.shared.CountSuffixDto
import com.zaroslikov.data.room.repository.feedBase
import com.zaroslikov.data.room.repository.inFeedUnit
import com.zaroslikov.data.room.table.ferma.SaleTable
import com.zaroslikov.data.room.table.ferma.WriteOffTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedStockReserved

interface FeedReservationDao {
    @Query("""
        SELECT DISTINCT i.suffix FROM feed_ingredient i
        JOIN feed_batch b ON i.batchId=b.id
        WHERE b.projectId=:id AND b.legacyId IS NULL AND i.title=:title AND i.origin=:origin
          AND b.quantity - COALESCE((SELECT SUM(c.quantity) FROM feed_consumption c
                                     WHERE c.batchId=b.id), 0.0) > 1e-10
    """)
    suspend fun reservedFeedUnits(id: Long, title: String, origin: ProductOrigin): List<Suffix>

    @Query("SELECT count, suffix FROM ($PRODUCTION_STOCK) WHERE title=:title")
    suspend fun productionBalance(id: Long, title: String): List<CountSuffixDto>

    @Query("SELECT count, suffix FROM ($PURCHASE_STOCK) WHERE title=:title")
    suspend fun purchaseBalance(id: Long, title: String): List<CountSuffixDto>
}

// Inspect the resulting balance inside the same transaction. An edit has already replaced
// its old quantity, and all rows of a processing recipe are included before this check.
private suspend fun FeedReservationDao.checkReservedBalance(
    project: Long, title: String, origin: ProductOrigin?, unit: Suffix
) {
    if (origin == null || origin == ProductOrigin.SALE) return
    val base = unit.feedBase()
    if (reservedFeedUnits(project, title, origin).none { it.feedBase() == base }) return
    val rows = if (origin == ProductOrigin.ADD) productionBalance(project, title) else purchaseBalance(project, title)
    val free = rows.filter { it.suffix.feedBase() == base }
        .sumOf { it.count.inFeedUnit(it.suffix, base).toBigDecimal() }
    if (free.toDouble() < -1e-10) throw FeedStockReserved(title)
}

internal suspend fun FeedReservationDao.checkFeedReservation(item: SaleTable) {
    if (item.animalId == null && item.animalCountId == null)
        checkReservedBalance(item.idPT, item.title, item.productOrigin, item.countSuffix)
}

internal suspend fun FeedReservationDao.checkFeedReservation(item: WriteOffTable) {
    if (item.animalCountId == null)
        checkReservedBalance(item.idPT, item.title, item.productOrigin, item.countSuffix)
}

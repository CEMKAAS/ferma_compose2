package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.WarehouseDao
import com.zaroslikov.data.room.mapper.dto.shared.toDomainCountSuffix
import com.zaroslikov.data.room.mapper.dto.shared.toDomainTitleCountSuffix
import com.zaroslikov.domain.models.dto.shared.DomainCountSuffix
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedPart
import com.zaroslikov.domain.repository.WarehouseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class WarehouseRepositoryImpl @Inject constructor(private val warehouseDao: WarehouseDao) :
    WarehouseRepository {
    override fun getFeedReservations(id: Long): Flow<List<FeedPart>> =
        warehouseDao.getFeedReservations(id).map { rows ->
            rows.map { row ->
                FeedPart(
                    FeedKey(row.title, row.origin, row.suffix), checkNotNull(row.sourceId),
                    row.amount, row.quantity, row.cost, row.allocated
                )
            }
        }

    override fun getCurrentBalanceWarehouse(id: Long): Flow<List<DomainTitleCountSuffix>> {
        return warehouseDao.getCurrentBalanceWarehouse(id)
            .map { it -> it.map { it.toDomainTitleCountSuffix() } }
    }

    override fun getCurrentExpensesWarehouse(id: Long): Flow<List<DomainTitleCountSuffix>> {
        return warehouseDao.getCurrentExpensesWarehouse(id)
            .map { it -> it.map { it.toDomainTitleCountSuffix() } }
    }

    override fun getCurrentBalanceProductList(
        name: String,
        id: Long
    ): Flow<List<DomainCountSuffix>> {
        return warehouseDao.getCurrentBalanceProductList(name, id)
            .map { it -> it.map { it.toDomainCountSuffix() } }
    }

    override fun getCurrentExpensesProductList(
        name: String,
        id: Long
    ): Flow<List<DomainCountSuffix>> {
        return warehouseDao.getCurrentExpensesProductList(name, id)
            .map { it -> it.map { it.toDomainCountSuffix() } }
    }
}

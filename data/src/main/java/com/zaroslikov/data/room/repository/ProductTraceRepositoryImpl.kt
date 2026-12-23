package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.AddDao
import com.zaroslikov.data.room.dao.SaleDao
import com.zaroslikov.data.room.dao.WriteOffDao
import com.zaroslikov.data.room.mapper.dto.trace.toDomainMap
import com.zaroslikov.data.room.mapper.table.toDomainMap
import com.zaroslikov.domain.models.dto.trace.DomainProductTrace
import com.zaroslikov.domain.repository.ProductTraceRepository
import com.zaroslikov.domain.repository.RecyclingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Собирает все операции продукта вместе с партиями переработки. Схема БД не меняется —
 * только запросы на чтение, поэтому отдельный DAO не нужен.
 */
class ProductTraceRepositoryImpl @Inject constructor(
    private val addDao: AddDao,
    private val saleDao: SaleDao,
    private val writeOffDao: WriteOffDao,
    private val recyclingRepository: RecyclingRepository
) : ProductTraceRepository {

    override fun getProductTrace(idPT: Long, title: String): Flow<DomainProductTrace> =
        combine(
            addDao.getTraceAddList(idPT, title),
            saleDao.getTraceSaleList(idPT, title),
            writeOffDao.getTraceWriteOffList(idPT, title),
            recyclingRepository.getRecyclingList(idPT)
        ) { production, sales, writeOffs, batches ->
            val usedBatchIds = writeOffs.mapNotNull { it.recyclingId }.toSet()
            DomainProductTrace(
                production = production.map { it.toDomainMap() },
                sales = sales.map { it.toDomainMap() },
                writeOffs = writeOffs.map { it.toDomainMap() },
                recyclingUsingProduct = batches.filter { it.recycling.id in usedBatchIds },
                recyclingProducingProduct = batches.mapNotNull { batch ->
                    val products = batch.products.filter { it.title == title }
                    if (products.isEmpty()) null else batch.copy(products = products)
                }
            )
        }
}

package com.zaroslikov.data.room.mapper.table

import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedConsumptionTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.data.room.table.ferma.FeedPlanTable
import com.zaroslikov.data.room.table.ferma.FeedShareTable
import com.zaroslikov.domain.models.table.FeedBackup
import com.zaroslikov.domain.models.table.FeedBatchRecord
import com.zaroslikov.domain.models.table.FeedConsumptionRecord
import com.zaroslikov.domain.models.table.FeedIngredientRecord
import com.zaroslikov.domain.models.table.FeedPlanRecord
import com.zaroslikov.domain.models.table.FeedShareRecord

/** Снимок в той же транзакции, что покупки и движения склада. */
suspend fun FeedDao.exportFeed() = FeedBackup(
    batches = exportBatches().map {
        FeedBatchRecord(
            it.id, it.projectId, it.name, it.quantity, it.suffix,
            it.cost, it.currency, it.created, it.legacyId
        )
    },
    ingredients = exportIngredients().map {
        FeedIngredientRecord(
            it.id, it.batchId, it.writeOffId, it.sourceId, it.title,
            it.origin, it.suffix, it.amount, it.quantity, it.cost, it.allocated
        )
    },
    plans = exportPlans().map {
        FeedPlanRecord(it.batchId, it.payload, it.next, it.warning)
    },
    consumptions = exportConsumptions().map {
        FeedConsumptionRecord(
            it.id, it.batchId, it.token, it.planned, it.actual,
            it.quantity, it.cost, it.disposal, it.writeOffId
        )
    },
    shares = exportShares().map {
        FeedShareRecord(it.consumptionId, it.animalId, it.name, it.heads, it.quantity, it.cost, it.charged)
    },
)

suspend fun FeedDao.restoreFeed(data: FeedBackup) {
    clearBatches()
    data.batches.forEach {
        insert(FeedBatchTable(
            it.id, it.projectId, it.name, it.quantity, it.suffix,
            it.cost, it.currency, it.created, it.legacyId
        ))
    }
    data.ingredients.forEach {
        insert(FeedIngredientTable(
            it.id, it.batchId, it.writeOffId, it.sourceId, it.title,
            it.origin, it.suffix, it.amount, it.quantity, it.cost, it.allocated
        ))
    }
    data.plans.forEach {
        savePlan(FeedPlanTable(it.batchId, it.payload, it.next, it.warning))
    }
    data.consumptions.forEach {
        insert(FeedConsumptionTable(
            it.id, it.batchId, it.token, it.planned, it.actual,
            it.quantity, it.cost, it.disposal, it.writeOffId
        ))
    }
    data.shares.forEach {
        insert(FeedShareTable(it.consumptionId, it.animalId, it.name, it.heads, it.quantity, it.cost, it.charged))
    }
}

package com.zaroslikov.domain.models.table

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.serialization.Serializable

@Serializable
data class FeedBackup(
    val batches: List<FeedBatchRecord> = emptyList(),
    val ingredients: List<FeedIngredientRecord> = emptyList(),
    val plans: List<FeedPlanRecord> = emptyList(),
    val consumptions: List<FeedConsumptionRecord> = emptyList(),
    val shares: List<FeedShareRecord> = emptyList(),
)

@Serializable
data class FeedBatchRecord(
    val id: Long,
    val projectId: Long,
    val name: String,
    val quantity: Double,
    val suffix: Suffix,
    val cost: Double,
    val currency: Suffix,
    val created: String,
    val legacyId: Long?
)

@Serializable
data class FeedIngredientRecord(
    val id: Long,
    val batchId: Long,
    val writeOffId: Long?,
    val sourceId: Long?,
    val title: String,
    val origin: ProductOrigin,
    val suffix: Suffix,
    val amount: Double,
    val quantity: Double,
    val cost: Double,
    val allocated: Double
)

@Serializable
data class FeedPlanRecord(
    val batchId: Long,
    val payload: String,
    val next: String?,
    val warning: String?
)

@Serializable
data class FeedConsumptionRecord(
    val id: Long,
    val batchId: Long,
    val token: String,
    val planned: String?,
    val actual: String,
    val quantity: Double,
    val cost: Double,
    val disposal: Boolean,
    val writeOffId: Long?
)

@Serializable
data class FeedShareRecord(
    val consumptionId: Long,
    val animalId: Long,
    val name: String,
    val heads: Int,
    val quantity: Double,
    val cost: Double,
    val charged: Double
)

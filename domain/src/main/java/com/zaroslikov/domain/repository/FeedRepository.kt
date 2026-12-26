package com.zaroslikov.domain.repository

import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime

data class FeedKey(val title: String, val origin: ProductOrigin, val suffix: Suffix, val sourceId: Long? = null)
data class FeedStock(val key: FeedKey, val available: Double, val lots: List<FeedLot>)
data class FeedLot(val id: Long, val amount: Double, val cost: Double, val allocated: Double, val currency: Suffix?,
                   val date: LocalDate? = null)
data class FeedInput(val key: FeedKey, val amount: Double, val kgPerUnit: Double? = null)
data class FeedAnimal(val id: Long, val name: String, val heads: Int, val dailyKg: Double,
                      val herdId: Long?, val herdName: String?,
                      val type: String = "", val isGroup: Boolean = false,
                      val breed: String? = null, val sex: Boolean? = null,
                      val imagePath: String? = null, val currentIcon: AppIcon? = null,
                      val foodDay: Double = dailyKg / heads.coerceAtLeast(1),
                      val foodDaySuffix: Suffix = Suffix.KILOGRAM_DAY,
                      val pregnant: Boolean = false)
data class FeedIngredient(val input: FeedInput, val quantity: Double, val cost: Double)
data class FeedShare(val animalId: Long, val name: String, val heads: Int, val quantity: Double,
                     val cost: Double, val charged: Double)
data class FeedEvent(val actual: String, val planned: String?, val quantity: Double, val cost: Double,
                     val disposal: Boolean, val shares: List<FeedShare>, val id: Long = 0)

@Serializable
data class FeedPortion(val animalId: Long, val quantity: Double)

@Serializable
data class FeedSlot(val time: String, val quantity: Double)

// Local ISO date and HH:mm wall clock times. Weekdays use ISO 1..7.
@Serializable
data class FeedPlan(
    val portions: List<FeedPortion>,
    val automatic: Boolean = false,
    val paused: Boolean = false,
    val start: String = "",
    val end: String? = null,
    val everyDays: Int = 1,
    val weekdays: Set<Int> = emptySet(),
    val slots: List<FeedSlot> = emptyList()
)

data class FeedBatch(
    val id: Long, val name: String, val quantity: Double, val suffix: Suffix, val cost: Double,
    val currency: Suffix, val created: String, val legacyId: Long?, val ingredients: List<FeedIngredient>,
    val plan: FeedPlan?, val next: String?, val warning: String?, val events: List<FeedEvent>
) {
    val remaining = (quantity.toBigDecimal() - events.sumOf { it.quantity.toBigDecimal() })
        .toDouble().takeIf { it > 1e-10 } ?: 0.0
    val remainingCost = (cost.toBigDecimal() - events.sumOf { it.cost.toBigDecimal() }).toDouble().coerceAtLeast(0.0)
    val daily get() = plan?.takeIf { it.automatic && !it.paused && next != null }?.let {
        it.slots.sumOf { s -> s.quantity.toBigDecimal() }.toDouble() *
            if (it.weekdays.isEmpty()) 1.0 / it.everyDays else it.weekdays.size / 7.0
    } ?: 0.0
}

data class FeedState(val batches: List<FeedBatch> = emptyList(), val stock: List<FeedStock> = emptyList(),
                     val animals: List<FeedAnimal> = emptyList())

interface FeedRepository {
    fun observe(projectId: Long): Flow<FeedState>
    suspend fun prepare(
        projectId: Long, name: String, inputs: List<FeedInput>, currency: Suffix, plan: FeedPlan? = null
    ): Long
    suspend fun recipeStock(projectId: Long, batchId: Long): List<FeedStock>
    suspend fun editRecipe(projectId: Long, batchId: Long, name: String, inputs: List<FeedInput>)
    suspend fun assign(projectId: Long, batchId: Long, plan: FeedPlan)
    suspend fun give(projectId: Long, batchId: Long, portions: List<FeedPortion>, token: String)
    suspend fun editServing(projectId: Long, batchId: Long, eventId: Long, portions: List<FeedPortion>)
    suspend fun dispose(projectId: Long, batchId: Long, quantity: Double)
    suspend fun cancel(projectId: Long, batchId: Long)
    suspend fun refresh()
    suspend fun nextTime(): LocalDateTime?
    fun upcoming(): Flow<LocalDateTime?>
}

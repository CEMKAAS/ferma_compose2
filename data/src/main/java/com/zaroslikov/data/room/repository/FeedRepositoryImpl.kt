package com.zaroslikov.data.room.repository

import androidx.room.withTransaction
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.table.ferma.*
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject

internal object FeedCodec {
    private val json = Json { ignoreUnknownKeys = true }
    fun encode(plan: FeedPlan) = json.encodeToString(FeedPlan.serializer(), plan)
    fun decode(value: String) = json.decodeFromString(FeedPlan.serializer(), value)
}

class FeedRepositoryImpl @Inject constructor(private val db: AppDatabase) : FeedRepository {
    private val dao = db.feedDao()

    override fun observe(projectId: Long): Flow<FeedState> = db.invalidationTracker.createFlow(
        "feed_batch", "feed_ingredient", "feed_plan", "feed_consumption", "feed_share",
        "add_table", "expenses_table", "ExpensesAnimalTable", "sale_table", "write_off_table",
        "animal_table", "animal_herd_table", "animal_count_table"
    ).conflate().map { db.withTransaction { dao.state(projectId) } }.distinctUntilChanged()

    override suspend fun prepare(
        projectId: Long, name: String, inputs: List<FeedInput>, currency: Suffix, plan: FeedPlan?
    ): Long = db.withTransaction {
        require(dao.active(projectId)) { "Проект недоступен" }
        require(name.isNotBlank()) { "Введите название корма" }
        val now = LocalDateTime.now()
        val recipe = FeedMath.recipe(dao.inventory(projectId, dao.ingredients(projectId)), inputs, currency)
        val batch = FeedBatchTable(projectId = projectId, name = name.trim(),
            quantity = recipe.quantity, suffix = recipe.suffix, cost = recipe.cost,
            currency = currency, created = now.toString())
        val id = dao.insert(batch)
        reserve(batch.copy(id = id), recipe)
        if (plan != null) assign(projectId, id, plan)
        id
    }

    private suspend fun reserve(batch: FeedBatchTable, recipe: FeedRecipe) {
        val date = LocalDateTime.parse(batch.created)
        // A larger recipe can draw both a reserved and a free portion of the same receipt.
        // Keep their exact prices but write just one transfer per receipt.
        for (parts in recipe.parts.groupBy { it.key to it.sourceId }.values) {
            val part = if (parts.size == 1) parts.single() else parts.first().copy(
                amount = parts.sumOf { it.amount.toBigDecimal() }.toDouble(),
                quantity = parts.sumOf { it.quantity.toBigDecimal() }.toDouble(),
                cost = parts.sumOf { it.cost.toBigDecimal() }.toDouble(),
                allocated = parts.sumOf { it.allocated.toBigDecimal() }.toDouble()
            )
            val writeOff = dao.writeOff(WriteOffTable(
                title = part.key.title, count = part.amount, countSuffix = part.key.suffix,
                price = null, priceAll = null, priceSuffix = batch.currency, category = "На корм",
                productOrigin = part.key.origin, day = date.dayOfMonth, month = date.monthValue,
                year = date.year, status = false, note = "Приготовлено — ${batch.name}", idPT = batch.projectId
            ))
            dao.insert(FeedIngredientTable(batchId = batch.id, writeOffId = writeOff, sourceId = part.sourceId,
                title = part.key.title, origin = part.key.origin, suffix = part.key.suffix,
                amount = part.amount, quantity = part.quantity, cost = part.cost, allocated = part.allocated))
        }
    }

    private suspend fun editable(projectId: Long, id: Long): FeedBatchTable {
        val batch = dao.batch(id)
        require(batch != null && batch.projectId == projectId && dao.active(projectId)) {
            "Партия недоступна в этом проекте"
        }
        return batch
    }

    private suspend fun availableFor(batch: FeedBatchTable) = dao.inventory(
        batch.projectId, dao.ingredients(batch.projectId), batch
    )

    override suspend fun recipeStock(projectId: Long, batchId: Long) = db.withTransaction {
        availableFor(editable(projectId, batchId))
    }

    override suspend fun editRecipe(
        projectId: Long, batchId: Long, name: String, inputs: List<FeedInput>
    ) = db.withTransaction {
        val batch = editable(projectId, batchId)
        require(name.isNotBlank()) { "Введите название корма" }
        val original = dao.components(batchId)
        val previous = original.map { it.input(batch.suffix) }.groupBy { it.key }.values.map { rows ->
            rows.first().copy(amount = rows.sumOf { it.amount })
        }
        val title = name.trim()
        if (inputs.isNotEmpty() && previous.size == inputs.size && previous.toSet() == inputs.toSet()) {
            if (title != batch.name) {
                dao.updateBatch(batch.copy(name = title))
                dao.renamePreparation(projectId, batchId, "Приготовлено — $title")
                dao.renameDisposals(projectId, batchId, title)
            }
            return@withTransaction
        }
        val recipe = FeedMath.recipe(availableFor(batch), inputs, batch.currency)
        if (recipe.suffix != batch.suffix) {
            val plan = dao.plan(batchId)?.let { FeedCodec.decode(it.payload) }
            require(dao.used(batchId).quantity == 0.0 && plan?.automatic != true && plan?.portions.isNullOrEmpty()) {
                "Нельзя менять единицу измерения корма с выдачами или планом кормления"
            }
        }
        val updated = batch.copy(name = title, quantity = recipe.quantity, suffix = recipe.suffix,
            cost = recipe.cost, legacyId = null)
        release(batch, deleting = false)
        dao.updateBatch(updated)
        reserve(updated, recipe)
        if (batch.name != updated.name) dao.renameDisposals(projectId, batchId, updated.name)
        dao.repriceRecipe(updated, batch, original.sumOf { it.allocated })
    }

    override suspend fun cancel(projectId: Long, batchId: Long) = db.withTransaction {
        release(editable(projectId, batchId), deleting = true)
    }

    private suspend fun release(batch: FeedBatchTable, deleting: Boolean) {
        batch.legacyId?.let {
            require(dao.releaseLegacyPurchase(batch.projectId, it) == 1) { "Исходная покупка не найдена" }
        }
        val ids = dao.components(batch.id).mapNotNullTo(mutableSetOf()) { it.writeOffId }
        if (deleting) {
            dao.batchEvents(batch.id).mapNotNullTo(ids) { it.writeOffId }
            // Room cascades through ingredients, schedule, consumption and animal shares.
            dao.deleteBatch(batch.id)
        } else {
            dao.deleteComponents(batch.id)
        }
        ids.forEach {
            require(dao.deleteDetachedWriteOff(batch.projectId, it) == 1) { "Не удалось отменить списание корма" }
        }
    }

    override suspend fun assign(projectId: Long, batchId: Long, plan: FeedPlan) = db.withTransaction {
        val batch = editable(projectId, batchId)
        require(dao.used(batchId).quantity < batch.quantity) { "Корм закончился" }
        val now = LocalDateTime.now()
        if (!plan.paused) dao.validateRecipients(batch, plan.portions)
        if (plan.automatic) {
            require(plan.slots.all { it.quantity.isFinite() && it.quantity > 0 }) { "Проверьте размеры порций" }
            require(plan.end == null || plan.end.orEmpty() >= plan.start) { "Проверьте даты кормления" }
            val saved = dao.plan(batchId)
            if (saved != null) {
                val previous = FeedCodec.decode(saved.payload)
                // Changing shares must not reschedule an already processed or pending delivery.
                if (previous.portions != plan.portions && previous.copy(portions = plan.portions) == plan) {
                    if (plan.paused) dao.validateRecipients(batch, plan.portions)
                    dao.savePlan(saved.copy(payload = FeedCodec.encode(plan)))
                    return@withTransaction
                }
            }
        }
        val next = FeedMath.next(plan, now)
        require(!plan.automatic || plan.paused || next != null) { "В расписании нет будущих выдач" }
        dao.savePlan(FeedPlanTable(batchId, FeedCodec.encode(plan), next?.toString(), null))
    }

    override suspend fun give(
        projectId: Long, batchId: Long, portions: List<FeedPortion>, token: String
    ) = db.withTransaction {
        val batch = editable(projectId, batchId)
        require(token.isNotBlank()) { "Не указан номер операции" }
        dao.consume(batch, "manual:$token", LocalDateTime.now(), portions, portions.sumOf { it.quantity })
        Unit
    }

    override suspend fun editServing(
        projectId: Long, batchId: Long, eventId: Long, portions: List<FeedPortion>
    ) = db.withTransaction {
        dao.correctServing(editable(projectId, batchId), eventId, portions)
    }

    override suspend fun dispose(projectId: Long, batchId: Long, quantity: Double) = db.withTransaction {
        val batch = editable(projectId, batchId)
        dao.consume(batch, "dispose:${UUID.randomUUID()}", LocalDateTime.now(), emptyList(), quantity,
            disposal = true)
        Unit
    }

    override suspend fun nextTime() = dao.nextTime()?.let(LocalDateTime::parse)
    override fun upcoming() = dao.upcoming().map { it?.let(LocalDateTime::parse) }.distinctUntilChanged()
    override suspend fun refresh() = refreshAt(LocalDateTime.now())

    internal suspend fun refreshAt(now: LocalDateTime) {
        db.withTransaction { dao.migrateLegacy(db.expensesDao(), now) }
        // Each occurrence commits its receipt and advances the cursor together.
        // A killed worker can continue from the first unprocessed occurrence.
        while (db.withTransaction { processFirst(now) }) { /* next due occurrence */ }
    }

    private suspend fun processFirst(now: LocalDateTime): Boolean {
        val saved = dao.due(now.toString()).firstOrNull() ?: return false
        val batch = checkNotNull(dao.batch(saved.batchId))
        val time = LocalDateTime.parse(saved.next)
        val plan = FeedCodec.decode(saved.payload)
        val slot = plan.slots.single { it.time == time.toLocalTime().toString() }
        val next = FeedMath.next(plan, time)
        val exhausted = try {
            if (!dao.active(batch.projectId)) throw FeedRefusal("Проект в архиве")
            dao.consume(batch, "auto:$time", now, plan.portions, slot.quantity, planned = time.toString())
        } catch (e: FeedRefusal) {
            dao.savePlan(saved.copy(payload = FeedCodec.encode(plan.copy(paused = true)),
                warning = e.message, next = null))
            return true
        }
        dao.savePlan(saved.copy(next = if (exhausted) null else next?.toString(), warning = null))
        return true
    }
}

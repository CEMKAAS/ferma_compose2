package com.zaroslikov.fermacompose2.ui.start.settings

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedPlan
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs

// Проверяем до замены проектов. Ошибка при восстановлении таблиц уже не вернёт старые данные.
internal fun BackupData.validateFeed(json: Json) {
    val batches = feed.batches.associateBy { it.id }
    val events = feed.consumptions.associateBy { it.id }
    val byBatch = feed.consumptions.groupBy { it.batchId }
    require(batches.size == feed.batches.size && events.size == feed.consumptions.size)
    require(feed.ingredients.distinctBy { it.id }.size == feed.ingredients.size)
    require(feed.plans.distinctBy { it.batchId }.size == feed.plans.size)
    require(feed.shares.distinctBy { it.consumptionId to it.animalId }.size == feed.shares.size)
    val projects = projectTable.mapTo(hashSetOf()) { it.id }
    val purchases = expensesTable.associateBy { it.id }
    val products = addTable.associateBy { it.id }
    val movements = writeOff.associateBy { it.id }
    val animals = animalTable.associateBy { it.id }
    val legacy = mutableSetOf<Long>()
    val usedMovements = mutableSetOf<Long>()
    val tokens = mutableSetOf<Pair<Long, String>>()
    val servedAtClosure = mutableMapOf<Long, java.math.BigDecimal>()
    val withDisposal = mutableSetOf<Long>()

    batches.values.forEach { batch ->
        require(batch.id > 0 && batch.projectId in projects && batch.quantity > 0 && batch.cost >= 0)
        val entries = byBatch[batch.id].orEmpty()
        val used = entries.sumOf { it.quantity }
        require(used <= batch.quantity + 1e-10)
        if (entries.any { it.disposal }) withDisposal += batch.id
        if (batch.quantity - used <= 1e-10 && entries.any { !it.disposal }) {
            servedAtClosure[batch.id] = entries.filterNot { it.disposal }.sumOf { it.quantity.toBigDecimal() }
        }
        LocalDateTime.parse(batch.created)
        batch.legacyId?.let { id ->
            val source = purchases.getValue(id)
            require(legacy.add(id) && source.isFood && source.idPT == batch.projectId)
        }
    }
    feed.ingredients.forEach { part ->
        val batch = batches.getValue(part.batchId)
        require(part.id > 0 && part.quantity > 0 && part.amount > 0)
        val source = requireNotNull(part.sourceId)
        val project = when (part.origin) {
            ProductOrigin.ADD -> products.getValue(source).idPT
            ProductOrigin.EXPENSES -> purchases.getValue(source).idPT
            else -> error("Недопустимый источник корма")
        }
        require(project == batch.projectId)
        if (batch.legacyId != null) {
            require(part.origin == ProductOrigin.EXPENSES && source == batch.legacyId)
        }
        val id = part.writeOffId
        val served = servedAtClosure[batch.id]
        if (id != null) {
            val row = movements.getValue(id)
            require(usedMovements.add(id) && row.idPT == project && row.productOrigin == part.origin)
            require(row.title == part.title && row.countSuffix == part.suffix && row.count > 0 &&
                row.category == "На корм" && !row.status && row.price == null && row.priceAll == null &&
                row.recyclingId == null && row.animalCountId == null)
            val expected = when (row.note) {
                "Приготовлено — ${batch.name}" -> part.amount // older backup, converted by refresh()
                "На корм — ${batch.name}" -> FeedMath.servedAmount(part.amount, batch.quantity,
                    requireNotNull(served), batch.id in withDisposal)
                else -> error("Недопустимое списание корма")
            }
            require(abs(row.count - expected) <= 1e-10)
        } else if (batch.legacyId == null) {
            require(served == null)
        }
    }
    require(feed.ingredients.map { it.batchId }.toSet() == batches.keys)
    events.values.forEach { event ->
        val batch = batches.getValue(event.batchId)
        val project = batch.projectId
        LocalDateTime.parse(event.actual)
        require(event.id > 0 && event.quantity > 0 && tokens.add(event.batchId to event.token))
        require(event.token.substringAfter(':', "").isNotBlank())
        when {
            event.disposal -> {
                val id = requireNotNull(event.writeOffId)
                require(event.planned == null && event.token.startsWith("dispose:"))
                val row = movements.getValue(id)
                require(usedMovements.add(id) && row.idPT == project)
                require(row.category == "Утилизация корма" && row.productOrigin == null &&
                    row.title == batch.name && row.countSuffix == batch.suffix && row.count == event.quantity &&
                    row.recyclingId == null && row.animalCountId == null && row.price == null && row.priceAll == null)
            }
            event.planned != null -> {
                val time = LocalDateTime.parse(event.planned)
                require(event.writeOffId == null && event.token == "auto:$time")
            }
            else -> require(event.writeOffId == null && event.token.startsWith("manual:"))
        }
    }
    feed.shares.forEach { share ->
        val event = events.getValue(share.consumptionId)
        require(!event.disposal && share.animalId > 0)
        // Исторические доли сохраняются и после удаления животного.
        animals[share.animalId]?.let { require(it.idPT == batches.getValue(event.batchId).projectId) }
    }
    feed.plans.forEach { row ->
        val batch = batches.getValue(row.batchId)
        val plan = json.decodeFromString(FeedPlan.serializer(), row.payload)
        require(plan.portions.distinctBy { it.animalId }.size == plan.portions.size)
        require(plan.portions.isNotEmpty() || (batch.legacyId != null && !plan.automatic && row.next == null))
        plan.portions.forEach { part ->
            require(part.animalId > 0 && part.quantity > 0)
            animals[part.animalId]?.let { require(it.idPT == batch.projectId) }
        }
        require(plan.everyDays > 0 && plan.weekdays.all { it in 1..7 })
        val start = plan.start.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
        plan.end?.let { require(LocalDate.parse(it) >= requireNotNull(start)) }
        require(!plan.automatic || (start != null && plan.slots.isNotEmpty()))
        require(plan.slots.distinctBy { it.time }.size == plan.slots.size)
        plan.slots.forEach { slot ->
            require(slot.quantity > 0 && slot.time.length == 5 && LocalTime.parse(slot.time).toString() == slot.time)
        }
        row.next?.let {
            val next = LocalDateTime.parse(it)
            require(next.toString() == it && FeedMath.next(plan, next.minusNanos(1)) == next)
            require((batch.id to "auto:$next") !in tokens)
        }
    }
}

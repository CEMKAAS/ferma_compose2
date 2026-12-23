package com.zaroslikov.fermacompose2.ui.start.settings

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedPlan
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// Проверяем до замены проектов. Ошибка при восстановлении таблиц уже не вернёт старые данные.
internal fun BackupData.validateFeed(json: Json) {
    val batches = feed.batches.associateBy { it.id }
    val events = feed.consumptions.associateBy { it.id }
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

    batches.values.forEach { batch ->
        require(batch.id > 0 && batch.projectId in projects && batch.quantity > 0 && batch.cost >= 0)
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
            require(part.origin == ProductOrigin.EXPENSES && source == batch.legacyId && part.writeOffId == null)
        } else {
            val id = requireNotNull(part.writeOffId)
            val row = movements.getValue(id)
            require(usedMovements.add(id) && row.idPT == project && row.productOrigin == part.origin)
        }
    }
    require(feed.ingredients.map { it.batchId }.toSet() == batches.keys)
    events.values.forEach { event ->
        val project = batches.getValue(event.batchId).projectId
        LocalDateTime.parse(event.actual)
        require(event.id > 0 && event.quantity > 0 && tokens.add(event.batchId to event.token))
        require(event.token.substringAfter(':', "").isNotBlank())
        when {
            event.disposal -> {
                val id = requireNotNull(event.writeOffId)
                require(event.planned == null && event.token.startsWith("dispose:"))
                require(usedMovements.add(id) && movements.getValue(id).idPT == project)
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

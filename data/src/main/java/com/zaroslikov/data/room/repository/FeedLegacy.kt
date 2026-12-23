package com.zaroslikov.data.room.repository

import com.zaroslikov.data.room.dao.ExpensesDao
import com.zaroslikov.data.room.dao.FeedDao
import com.zaroslikov.data.room.table.ferma.*
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit.DAYS

// Run after migration and after restoring an older backup. Hiding the old projection
// and opening its remaining balance must commit together, including after a retry.
internal suspend fun FeedDao.migrateLegacy(expenses: ExpensesDao, now: LocalDateTime) {
    for (row in legacy()) {
        if (expenses.hideActiveFeed(row.id, row.idPT) != 1) continue
        if (batches(row.idPT).any { it.legacyId == row.id }) continue
        val scale = FeedMath.kg(row.countSuffix) ?: row.weight?.takeIf { it.isFinite() && it > 0 }?.let {
            it * (row.weightSuffix?.let(FeedMath::kg) ?: 1.0)
        }
        val suffix = if (scale == null) row.countSuffix else Suffix.KILOGRAM
        val quantity = row.count * (scale ?: 1.0)
        if (!quantity.isFinite() || quantity <= 0.0) continue
        val purchased = try {
            LocalDate.of(row.year, row.month, row.day)
        } catch (_: DateTimeException) {
            now.toLocalDate()
        }
        val elapsed = DAYS.between(purchased, now.toLocalDate()).coerceAtLeast(0)
        // A daily mass cannot be subtracted from a number of bags with unknown weight.
        val sourceUnit = if (FeedMath.kg(row.countSuffix) != null) row.countSuffix
            else row.weightSuffix?.takeIf { FeedMath.kg(it) != null } ?: Suffix.KILOGRAM
        val daily = if (scale == null) 0.0 else
            (row.feedFood?.takeIf { it.isFinite() && it > 0 } ?: 0.0) *
                (FeedMath.kg(row.feedFoodSuffix ?: sourceUnit) ?: 0.0)
        val left = (quantity.toBigDecimal() - daily.toBigDecimal() * elapsed.toBigDecimal()).toDouble()
        if (left <= 1e-10) continue
        val cost = FeedMath.proportion(row.priceAll ?: row.price, left, quantity)
        val id = insert(FeedBatchTable(projectId = row.idPT, name = row.title,
            quantity = left, suffix = suffix, cost = cost, currency = row.priceSuffix,
            created = purchased.atStartOfDay().toString(), legacyId = row.id))
        val old = legacyShares(row.id, row.idPT)
        val allocated = FeedMath.proportion(cost, old.sumOf { it.percentExpenses }.coerceIn(0.0, 100.0), 100.0)
        insert(FeedIngredientTable(batchId = id, writeOffId = null, sourceId = row.id, title = row.title,
            origin = ProductOrigin.EXPENSES, suffix = row.countSuffix, amount = left / (scale ?: 1.0),
            quantity = left, cost = cost, allocated = allocated))
        val animals = animals(row.idPT).associateBy { it.id }
        val assigned = old.distinctBy { it.idAnimal }
        val portions = assigned.mapNotNull { item ->
            val animal = animals[item.idAnimal] ?: return@mapNotNull null
            val weight = item.percentExpenses.takeIf { it > 0.0 } ?: animal.dailyKg
            if (weight > 0) FeedPortion(animal.id, weight) else null
        }
        val canSchedule = daily > 0 && portions.isNotEmpty() && portions.size == assigned.size
        val plan = if (canSchedule) {
            val amounts = FeedMath.split(daily, portions, 12)
            FeedPlan(portions.mapIndexed { i, part -> part.copy(quantity = amounts[i]) },
                automatic = true, start = maxOf(now.toLocalDate(), purchased).plusDays(1).toString(),
                slots = listOf(FeedSlot("00:00", daily)))
        } else FeedPlan(emptyList())
        val warning = when {
            scale == null && (row.feedFood ?: 0.0) > 0 ->
                "Масса единицы неизвестна. Настройте кормление в единицах запаса"
            daily > 0 && !canSchedule ->
                "Раньше расходовалось $daily кг в день. Выберите получателей и время кормления"
            else -> null
        }
        savePlan(FeedPlanTable(id, FeedCodec.encode(plan), FeedMath.next(plan, now)?.toString(), warning))
    }
}

package com.zaroslikov.domain.repository

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.math.BigDecimal
import java.math.RoundingMode.HALF_UP
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit.DAYS

data class FeedPart(val key: FeedKey, val sourceId: Long, val amount: Double,
                    val quantity: Double, val cost: Double, val allocated: Double)
data class FeedRecipe(val quantity: Double, val suffix: Suffix, val cost: Double, val parts: List<FeedPart>)

object FeedMath {
    // At closure each ingredient contributes the same fraction to the served ration.
    // Keep source units (pieces, litres, grams) and avoid currency rounding here.
    fun servedAmount(amount: Double, batch: Double, served: BigDecimal, hasDisposal: Boolean): Double =
        if (!hasDisposal) amount else amount.toBigDecimal().multiply(served)
            .divide(batch.toBigDecimal(), java.math.MathContext.DECIMAL128).toDouble()

    fun kg(suffix: Suffix): Double? = when (suffix) {
        Suffix.GRAM, Suffix.GRAM_DAY -> 0.001
        Suffix.KILOGRAM, Suffix.KILOGRAM_DAY -> 1.0
        Suffix.TONS, Suffix.TONS_DAY -> 1000.0
        else -> null
    }

    fun recipe(stock: List<FeedStock>, inputs: List<FeedInput>, currency: Suffix): FeedRecipe {
        require(inputs.isNotEmpty()) { "Выберите ингредиенты" }
        val single = inputs.singleOrNull()
        val suffix = if (single != null && kg(single.key.suffix) == null && single.kgPerUnit == null)
            single.key.suffix else Suffix.KILOGRAM
        val rows = stock.associateBy { it.key }
        val selected = mutableSetOf<FeedKey>()
        val parts = mutableListOf<FeedPart>()
        for ((key, amount, weight) in inputs) {
            require(amount.isFinite() && amount > 0) { "Укажите количество для «${key.title}»" }
            val factor = kg(key.suffix) ?: weight ?: if (single != null) 1.0 else 0.0
            require(factor.isFinite() && factor > 0) { "Укажите массу единицы для «${key.title}»" }
            // Older callers without a receipt id may only use an unambiguous purchase.
            val row = rows[key] ?: if (key.origin == ProductOrigin.EXPENSES && key.sourceId == null) {
                stock.singleOrNull { it.key.copy(sourceId = null) == key }
                    ?: throw IllegalArgumentException("Выберите конкретную покупку «${key.title}»")
            } else null
            require(row != null && amount <= row.available + 1e-10) { "Недостаточно на складе — ${key.title}" }
            require(selected.add(row.key)) { "Ингредиент выбран дважды" }
            var left = amount.coerceAtMost(row.available).toBigDecimal()
            for (lot in row.lots) {
                if (left.signum() <= 0) break
                require(key.sourceId == null || key.sourceId == lot.id) { "Покупка изменилась — ${key.title}" }
                require(lot.currency == null || lot.currency == currency || lot.cost == 0.0) {
                    "Валюта покупки «${key.title}» отличается от валюты проекта"
                }
                val take = minOf(left, lot.amount.toBigDecimal())
                val cost = proportion(lot.cost, take.toDouble(), lot.amount)
                val allocated = proportion(lot.allocated, take.toDouble(), lot.amount)
                parts += FeedPart(key, lot.id, take.toDouble(), (take * factor.toBigDecimal()).toDouble(),
                    cost, allocated.coerceIn(0.0, cost))
                left -= take
            }
            require(left.toDouble() < 1e-10) { "Остаток изменился — ${key.title}" }
        }
        val quantity = parts.sumOf { it.quantity.toBigDecimal() }.toDouble()
        val cost = parts.sumOf { it.cost.toBigDecimal() }.toDouble()
        require(quantity > 0 && quantity.isFinite() && cost.isFinite()) { "Проверьте количество и стоимость" }
        return FeedRecipe(quantity, suffix, cost, parts)
    }

    fun proportion(total: Double, part: Double, amount: Double): Double =
        total.toBigDecimal().multiply(part.toBigDecimal()).divide(amount.toBigDecimal(), 2, HALF_UP).toDouble()

    // Round cumulative shares so even three equal portions exhaust exactly the requested amount.
    fun split(total: Double, portions: List<FeedPortion>, scale: Int): List<Double> {
        require(portions.isNotEmpty() && portions.all { it.quantity.isFinite() && it.quantity > 0 }) {
            "Укажите положительную порцию для каждого получателя"
        }
        val sum = portions.sumOf { it.quantity.toBigDecimal() }
        var previous = BigDecimal.ZERO
        var accumulated = BigDecimal.ZERO
        return portions.map {
            accumulated += it.quantity.toBigDecimal()
            val until = total.toBigDecimal().multiply(accumulated).divide(sum, scale, HALF_UP)
            (until - previous).toDouble().also { previous = until }
        }
    }

    fun next(plan: FeedPlan, after: LocalDateTime): LocalDateTime? {
        if (!plan.automatic || plan.paused) return null
        require(plan.everyDays > 0 && plan.weekdays.all { it in 1..7 }) { "Проверьте периодичность" }
        val start = LocalDate.parse(plan.start)
        val end = plan.end?.let(LocalDate::parse)
        val times = plan.slots.map { LocalTime.parse(it.time) }.sorted()
        require(times.isNotEmpty() && times.distinct().size == times.size) { "Укажите разное время выдач" }
        var day = maxOf(start, after.toLocalDate())
        if (plan.weekdays.isEmpty()) {
            val offset = DAYS.between(start, day) % plan.everyDays
            if (offset > 0) day = day.plusDays(plan.everyDays - offset)
        }
        repeat(8) {
            if (end != null && day > end) return null
            if (plan.weekdays.isEmpty() || day.dayOfWeek.value in plan.weekdays) {
                for (time in times) {
                    val candidate = day.atTime(time)
                    if (candidate > after) return candidate
                }
            }
            day = day.plusDays(if (plan.weekdays.isEmpty()) plan.everyDays.toLong() else 1L)
        }
        return null
    }
}

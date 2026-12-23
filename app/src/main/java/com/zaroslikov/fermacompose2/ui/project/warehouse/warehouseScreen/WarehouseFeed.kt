package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.models.enums.Suffix
import java.math.BigDecimal

data class FoodListUi(
    val id: Long,
    val title: String,
    val daysEnd: Int?,
    val weightAll: Double,
    val weightSuffix: Suffix,
    val price: Double,
    val percentFloat: Float,
    val currency: Suffix,
)

data class WarehouseFeedSummary(
    val stockKilograms: Double = 0.0,
    val stockWithoutMass: Map<Suffix, Double> = emptyMap(),
    val dailyKilograms: Double = 0.0,
    val forecastDays: Int? = null,
    val partialForecast: Boolean = false,
)

internal data class WarehouseFeedSnapshot(
    val rows: List<FoodListUi>,
    val summary: WarehouseFeedSummary,
)

internal fun calculateWarehouseFeed(batches: List<FeedBatch>): WarehouseFeedSnapshot {
    val rows = mutableListOf<FoodListUi>()
    val stockWithoutMass = linkedMapOf<Suffix, Double>()
    var stockKilograms = BigDecimal.ZERO
    var forecastStockKilograms = BigDecimal.ZERO
    var dailyKilograms = BigDecimal.ZERO
    var hasStockWithoutConsumption = false

    for (batch in batches) {
        val remaining = batch.remaining
        if (remaining <= 0.0) continue
        val quantity = remaining.toBigDecimal()
        val daily = batch.daily.toBigDecimal()
        val shift = batch.suffix.kilogramShift()
        if (shift == null) {
            stockWithoutMass[batch.suffix] = stockWithoutMass.getOrDefault(batch.suffix, 0.0) + remaining
        } else {
            val kg = quantity.scaleByPowerOfTen(shift)
            stockKilograms += kg
            if (daily.signum() > 0) {
                forecastStockKilograms += kg
                dailyKilograms += daily.scaleByPowerOfTen(shift)
            } else hasStockWithoutConsumption = true
        }
        rows.add(
            FoodListUi(
                id = batch.id,
                title = batch.name,
                daysEnd = if (daily.signum() > 0) quantity.wholeDays(daily) else null,
                weightAll = remaining,
                weightSuffix = batch.suffix,
                price = batch.remainingCost,
                currency = batch.currency,
                percentFloat = (remaining / batch.quantity).toFloat(),
            )
        )
    }

    return WarehouseFeedSnapshot(
        rows = rows,
        summary = WarehouseFeedSummary(
            stockKilograms = stockKilograms.toDouble(),
            stockWithoutMass = stockWithoutMass,
            dailyKilograms = dailyKilograms.toDouble(),
            forecastDays = if (dailyKilograms.signum() > 0) forecastStockKilograms.wholeDays(dailyKilograms) else null,
            partialForecast = dailyKilograms.signum() > 0 && hasStockWithoutConsumption,
        ),
    )
}

private fun Suffix.kilogramShift(): Int? = when (this) {
    Suffix.GRAM, Suffix.GRAM_DAY -> -3
    Suffix.KILOGRAM, Suffix.KILOGRAM_DAY -> 0
    Suffix.TONS, Suffix.TONS_DAY -> 3
    else -> null
}

// Десятичный расчёт сохраняет целые сутки при дробных нормах и остатках.
private fun BigDecimal.wholeDays(daily: BigDecimal): Int =
    divideToIntegralValue(daily).min(Int.MAX_VALUE.toBigDecimal()).toInt()

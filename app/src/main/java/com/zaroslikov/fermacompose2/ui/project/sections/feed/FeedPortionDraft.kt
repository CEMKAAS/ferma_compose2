package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.*
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import kotlin.math.abs

// Keep the names and group sizes recorded at feeding time, including missing animals.
internal fun FeedEvent.servingRecipients(active: List<FeedAnimal>): List<FeedAnimal> {
    val current = active.associateBy { it.id }
    val recorded = shares.associate { share ->
        val animal = current[share.animalId]
        share.animalId to (animal?.copy(name = share.name, heads = share.heads,
            dailyKg = animal.dailyKg / animal.heads * share.heads)
            ?: FeedAnimal(share.animalId, share.name, share.heads, 0.0, null, null, isGroup = share.heads > 1))
    }
    return active.map { recorded[it.id] ?: it } + recorded.filterKeys { it !in current }.values
}

/** Plans from the previous editor store daily weights. The new form edits a single serving. */
internal fun initialServing(plan: FeedPlan?, servingSize: Double? = null): FeedSplit<Long> {
    val portions = plan?.portions.orEmpty()
    val total = portions.sumOf { it.quantity }
    val serving = servingSize ?: plan?.slots?.firstOrNull()?.quantity ?: total
    return FeedSplit.from(portions.associate {
        it.animalId to if (total == serving) it.quantity else it.quantity / total * serving
    }).toggle()
}

internal fun equalPortions(animals: List<FeedAnimal>, total: String) =
    FeedSplit.from(animals.associate { it.id to it.heads.toDouble() }).toggle().resize(total)

internal fun FeedPlan.withRecipients(animals: List<FeedAnimal>): FeedPlan {
    require(animals.isNotEmpty() && animals.all { it.heads > 0 })
    if (animals.map { it.id }.toSet() == portions.map { it.animalId }.toSet()) return this
    val total = portions.sumOf { it.quantity.toBigDecimal() }.toPlainString()
    val amounts = equalPortions(animals, total).amounts()
    return copy(portions = amounts.map { FeedPortion(it.key, it.value) })
}

internal fun servingByNorm(daily: Map<Long, Double>, count: Int, percent: Boolean): FeedSplit<Long> {
    val portion = FeedSplit.from(daily.mapValues { it.value / count })
    return if (percent) portion.toggle() else portion
}

internal fun portionRatio(amount: Double, total: Double): Double =
    if (total.isFinite() && total > 0 && amount.isFinite()) (amount / total).coerceIn(0.0, 1.0) else 0.0

/** Both values cover the whole recipient, including every head in a group. */
internal fun normDeviation(daily: Double, suffix: Suffix, dailyKg: Double): Float {
    val kg = FeedMath.kg(suffix) ?: return 0f
    if (!daily.isFinite() || !dailyKg.isFinite() || dailyKg <= 0.0) return 0f
    return abs(daily * kg / dailyKg - 1.0).coerceIn(0.0, 1.0).toFloat()
}

internal data class FeedScheduleDraft(
    val start: LocalDate, val end: LocalDate?, val interval: String,
    val byWeekday: Boolean, val weekdays: Set<Int>, val times: List<String>,
    val otherAmounts: List<String>? = null
) {
    fun slotsFor(serving: Double) = times.mapIndexed { i, time ->
        FeedSlot(time, if (i == 0 || otherAmounts == null) serving else otherAmounts[i - 1].number())
    }

    fun problem(serving: Double): String? = when {
        end != null && end < start -> "Дата окончания раньше начала"
        byWeekday && weekdays.isEmpty() -> "Выберите дни недели"
        !byWeekday && (interval.toIntOrNull() ?: 0) <= 0 -> "Интервал должен быть целым числом дней"
        times.distinct().size != times.size -> "Время выдач должно различаться"
        !slotsFor(serving).sumOf { it.quantity }.isFinite() -> "Слишком большое количество корма"
        slotsFor(serving).any { it.quantity <= 0 } -> "Введите количество для каждой выдачи"
        else -> null
    }

    fun plan(portions: List<FeedPortion>, serving: Double, paused: Boolean) = FeedPlan(
        portions, automatic = true, paused = paused, start = start.toString(), end = end?.toString(),
        everyDays = if (byWeekday) 1 else interval.toInt(),
        weekdays = if (byWeekday) weekdays else emptySet(),
        slots = slotsFor(serving).sortedBy { it.time }
    )

    companion object {
        fun from(plan: FeedPlan?): FeedScheduleDraft {
            val slots = plan?.slots.orEmpty()
            return FeedScheduleDraft(
                plan?.start?.takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: LocalDate.now(),
                plan?.end?.let(LocalDate::parse), (plan?.everyDays ?: 1).toString(),
                !plan?.weekdays.isNullOrEmpty(), plan?.weekdays.orEmpty(),
                slots.map { it.time }.ifEmpty { listOf("08:00") },
                if (slots.any { it.quantity != slots.first().quantity })
                    slots.drop(1).map { it.quantity.exact() } else null
            )
        }
    }
}

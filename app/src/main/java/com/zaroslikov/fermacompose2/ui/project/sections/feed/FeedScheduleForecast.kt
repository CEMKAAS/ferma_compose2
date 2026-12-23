package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedPlan
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit.DAYS

internal data class FeedScheduleForecast(
    val feedingDays: Long,
    val lastDate: LocalDate,
    val partialDayUntil: String? = null
)

internal fun FeedScheduleDraft.forecast(
    serving: Double, remaining: Double, now: LocalDateTime
): FeedScheduleForecast? {
    if (times.isEmpty() || problem(serving) != null) return null
    val plan = plan(emptyList(), serving, paused = false)
    val next = FeedMath.next(plan, now) ?: return null
    return plan.forecast(next, remaining, capAtEnd = true)
}

internal fun FeedBatch.stockForecast(): FeedScheduleForecast? {
    val schedule = plan?.takeIf { it.automatic && !it.paused } ?: return null
    val upcoming = next?.let(LocalDateTime::parse) ?: return null
    return schedule.forecast(upcoming, remaining, capAtEnd = false)
}

private fun FeedPlan.forecast(
    next: LocalDateTime, remaining: Double, capAtEnd: Boolean
): FeedScheduleForecast? {
    if (!remaining.isFinite() || remaining <= 1e-10) return null
    val first = next.toLocalDate()
    val slots = this.slots.sortedBy { it.time }
    val startIndex = slots.indexOfFirst { it.time == next.toLocalTime().toString() }
    if (startIndex < 0 || slots[startIndex].quantity > remaining + 1e-10) return null

    // Credit elapsed slots on the first day so all subsequent days have the same cost.
    val tolerance = 1e-10.toBigDecimal()
    val budget = remaining.toBigDecimal() + slots.take(startIndex).sumOf { it.quantity.toBigDecimal() }
    val daily = slots.sumOf { it.quantity.toBigDecimal() }
    val (whole, rest) = (budget + tolerance).divideAndRemainder(daily)
    var left = rest
    val extra = slots.takeWhile {
        left -= it.quantity.toBigDecimal()
        left.signum() >= 0
    }.size

    // Count only scheduled dates, including the end date. Skip whole weeks in constant time.
    val span = DAYS.between(first, end?.let(LocalDate::parse) ?: LocalDate.MAX)
    if (span < 0) return null
    val offsets = weekdays.map { (it - first.dayOfWeek.value + 7) % 7 }.sorted()
    val limit = if (offsets.isEmpty()) span / everyDays + 1
        else span / 7 * offsets.size + offsets.count { it <= span % 7 }
    // The editor previews the scheduled days. A saved batch may outlast its schedule.
    if (!capAtEnd && end != null && budget > daily * limit.toBigDecimal() + tolerance) return null
    val fullDays = minOf(whole, limit.toBigDecimal()).toLong()
    if (fullDays == limit && end == null) return null
    val partial = fullDays < limit && extra > 0
    val days = fullDays + if (partial) 1 else 0
    val index = days - 1
    val offset = if (offsets.isEmpty()) index * everyDays
        else index / offsets.size * 7 + offsets[(index % offsets.size).toInt()]
    return FeedScheduleForecast(days, first.plusDays(offset), if (partial) slots[extra - 1].time else null)
}

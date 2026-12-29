package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.domain.models.DomainAddTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.repository.FeedPart
import com.zaroslikov.fermacompose2.supportFun.conversation
import com.zaroslikov.fermacompose2.supportFun.conversation3
import com.zaroslikov.fermacompose2.supportFun.conversation4
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

private val purchaseDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

internal data class ProcessingStock(
    val title: String,
    val suffix: Suffix,
    val origin: ProductOrigin,
    val count: Double,
    val unitPrice: Double?,
    private val lots: List<ProcessingLot> = emptyList()
) {
    val key get() = "${origin.code}:${suffix.code}:$title"

    val purchaseDateLabel: String?
        get() {
            if (origin != ProductOrigin.EXPENSES) return null
            val latest = lots.firstOrNull { it.quantity > 0 } ?: return null
            val date = try {
                LocalDate.parse(latest.day.toString(), DateTimeFormatter.BASIC_ISO_DATE).format(purchaseDate)
            } catch (_: DateTimeParseException) {
                return null
            }
            // При FIFO старые приходы остаются в наличии, только если остаток превышает последний приход.
            return if (count > latest.quantity + 1e-9) "Последняя покупка $date" else "Добавлено $date"
        }

    fun priceFor(amount: Double): Double? {
        if (lots.isEmpty()) return unitPrice
        if (amount <= 0.0) return null
        var skip = (count - amount).coerceAtLeast(0.0)
        var left = amount
        var total = 0.0
        for (lot in lots) {
            if (lot.quantity <= 0) continue
            val skipped = minOf(skip, lot.quantity)
            skip -= skipped
            val used = minOf(left, lot.quantity - skipped)
            if (used <= 0) continue
            total += (lot.cost ?: return null) * used / lot.quantity
            left -= used
            if (left < 1e-9) return (total / amount).takeIf { it.isFinite() && it >= 0 }
        }
        return null
    }
}

// Приходы от новых к старым. Для FIFO пропускаем ту часть остатка, которая останется после списания.
internal data class ProcessingLot(val day: Int, val id: Long, val quantity: Double, val cost: Double?)

internal fun processingStock(
    own: List<DomainTitleCountSuffix>,
    purchased: List<DomainTitleCountSuffix>,
    production: List<DomainAddTable>,
    expenses: List<DomainExpensesTable>,
    settings: DomainSettings,
    reservations: List<FeedPart> = emptyList()
): List<ProcessingStock> {
    // Остаток уже уменьшен складом. Перед FIFO убираем из оценки именно занятые кормом приходы.
    val reserved = reservations.groupBy { it.key.origin to it.sourceId }
    fun List<FeedPart>.reservedCount() = sumOf { it.amount.conversation3(it.key.suffix, settings) }
    val lots = mutableMapOf<Triple<ProductOrigin, String, Suffix>, MutableList<ProcessingLot>>()
    production.forEach {
        val key = Triple(ProductOrigin.ADD, it.title, it.countSuffix.conversation4(settings))
        val total = it.count.conversation3(it.countSuffix, settings)
        val free = total - reserved[ProductOrigin.ADD to it.id].orEmpty().reservedCount()
        if (free <= 0.0) return@forEach
        lots.getOrPut(key) { mutableListOf() } += ProcessingLot(
            it.year * 10000 + it.month * 100 + it.day, it.id, free,
            (it.price * it.count * (free / total)).takeIf { cost -> cost > 0 && it.priceSuffix == settings.currencySuffix }
        )
    }
    expenses.filter { !it.isFood && it.animalId == null && it.animalCountId == null && it.animalVaccinationId == null }
        .forEach {
            val key = Triple(ProductOrigin.EXPENSES, it.title, it.countSuffix.conversation4(settings))
            val parts = reserved[ProductOrigin.EXPENSES to it.id].orEmpty()
            val free = it.count.conversation3(it.countSuffix, settings) - parts.reservedCount()
            if (free <= 0.0) return@forEach
            val cost = (it.priceAll ?: it.price) - parts.sumOf { part -> part.cost }
            lots.getOrPut(key) { mutableListOf() } += ProcessingLot(
                it.year * 10000 + it.month * 100 + it.day, it.id, free,
                cost.takeIf { value -> value >= 0 && it.priceSuffix == settings.currencySuffix }
            )
        }
    fun balances(rows: List<DomainTitleCountSuffix>, origin: ProductOrigin) =
        rows.groupBy { Triple(origin, it.title, it.suffix.conversation4(settings)) }.mapNotNull { (key, movements) ->
            val count = movements.sumOf { it.count.conversation3(it.suffix, settings) }
            if (!count.isFinite() || count < 1e-9) null
            else {
                val ordered = lots[key].orEmpty().sortedWith(compareByDescending<ProcessingLot> { it.day }.thenByDescending { it.id })
                val stock = ProcessingStock(key.second, key.third, origin, count, null, ordered)
                stock.copy(unitPrice = stock.priceFor(count))
            }
        }.sortedBy { it.title.lowercase() }
    return balances(own, ProductOrigin.ADD) + balances(purchased, ProductOrigin.EXPENSES)
}

internal fun convertUnitPrice(price: Double?, from: Suffix, to: Suffix): Double? {
    if (price == null || from == to) return price
    val units = 1.0.conversation(from, to)
    return if (units > 0) price / units else null
}

private val decimal = Regex("""(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)""")

internal fun String.processingValue(): Double? = trim().takeIf { decimal.matches(it) }
    ?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

internal fun Double.processingNumber(): String = if (!isFinite()) "—" else
    BigDecimal.valueOf(this).setScale(9, RoundingMode.HALF_UP).stripTrailingZeros()
        .toPlainString().replace('.', ',')

internal fun Double.moneyText(): String = if (!isFinite()) "—" else
    BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        .toPlainString().replace('.', ',')

private val shortTime = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru"))
internal fun LocalDateTime.shortMoment(): String = format(shortTime)
internal fun Long.remainingLabel(): String {
    if (this <= 0) return "Пора принять"
    val days = this / 1440
    val hours = this % 1440 / 60
    val minutes = this % 60
    return "Осталось " + listOfNotNull(
        if (days > 0) "$days д" else null,
        if (hours > 0) "$hours ч" else null,
        if (minutes > 0 && days == 0L) "$minutes мин" else null
    ).joinToString(" ")
}

internal fun RecyclingItem.batchProgress(): Float =
    if (products.isEmpty()) 0f else products.map { it.progress }.average().toFloat().coerceIn(0f, 1f)

internal fun RecyclingItem.startedAt(): LocalDateTime = with(recycling) {
    LocalDateTime.of(year, month, day, startHour ?: 0, startMinute ?: 0)
}

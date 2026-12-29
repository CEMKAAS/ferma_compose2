package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import java.io.Serializable
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class RawEstimate(val price: String = "", val total: String = "") : Serializable

/** Нулевая оценка — это указанная стоимость, в отличие от отсутствия цены. */
internal fun knownOutputTotal(amounts: List<Double?>): Double? =
    amounts.filterNotNull().reduceOrNull(Double::plus)

// Сравниваем с затратами только при известной стоимости всего сырья.
internal fun List<DomainWriteOffTable>.rawCost(): Double? = sumOf { it.priceAll ?: return null }

// Например, после списания 0,1 из 0,3 хранится 0,19999999999999998.
internal fun ProcessingStock.insufficient(quantity: Double) = quantity - count > 4 * Math.ulp(count)

/** Сохраняем ввод пользователя. Остатки и текущие цены берём из актуального списка склада. */
internal data class WizardDraft(
    val start: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES),
    val raw: Map<String, String> = emptyMap(),
    val outputs: List<WizardOutput> = listOf(WizardOutput()),
    val note: String = "",
    val estimates: Map<String, RawEstimate> = emptyMap()
) : Serializable {
    fun withRawCount(key: String, text: String): WizardDraft {
        val changed = copy(raw = raw + (key to text))
        val estimate = estimates[key] ?: return changed
        val total = estimate.price.processingValue()?.let { text.processingValue()?.times(it) }
        return changed.copy(estimates = estimates + (key to estimate.copy(total = total?.moneyText().orEmpty())))
    }

    fun rawNames(stock: List<ProcessingStock>) = stock.filter { it.key in raw }
        .map { it.title.trim().lowercase() }.toSet()

    fun startsLaterThan(now: LocalDateTime) =
        start.truncatedTo(ChronoUnit.MINUTES) > now.truncatedTo(ChronoUnit.MINUTES)

    fun validFor(step: Int, stock: List<ProcessingStock>, now: LocalDateTime): Boolean {
        if (raw.isEmpty()) return false
        val available = stock.associateBy { it.key }
        if (!available.keys.containsAll(raw.keys)) return false
        if (step == 1) return true
        if (startsLaterThan(now)) return false
        if (raw.any { (key, text) ->
                val quantity = text.processingValue() ?: 0.0
                quantity <= 0 || available.getValue(key).insufficient(quantity)
            }) return false
        if (step == 2) return true
        if (step >= 4 && estimates.any { (key, entry) ->
            val amount = raw[key]?.processingValue() ?: return@any false
            available.getValue(key).priceFor(amount) == null && (entry.price.isNotBlank() || entry.total.isNotBlank()) &&
                (entry.price.processingValue() == null || entry.total.processingValue() == null)
        }) return false
        val rawNames = rawNames(stock)
        return outputs.isNotEmpty() && outputs.all {
            it.error(start, rawNames) == null && (step == 3 || it.validPrice())
        }
    }

    fun ingredients(stock: List<ProcessingStock>, currency: Suffix): List<DomainWriteOffTable> {
        val available = stock.associateBy { it.key }
        return raw.map { (key, text) ->
            val item = available.getValue(key)
            val amount = requireNotNull(text.processingValue())
            val price = item.priceFor(amount) ?: estimates[key]?.price?.processingValue()
            DomainWriteOffTable(
                title = item.title, count = amount, countSuffix = item.suffix,
                price = price, priceAll = price?.times(amount),
                priceSuffix = currency, productOrigin = item.origin,
                year = start.year, month = start.monthValue, day = start.dayOfMonth,
                status = true, note = "", idPT = 0
            )
        }
    }
}

internal data class WizardOutput(
    val key: Int = 0,
    val title: String = "",
    val count: String = "",
    val unit: Suffix = Suffix.NO,
    val delayed: Boolean = false,
    val relative: Boolean = true,
    val hours: String = "",
    val minutes: String = "",
    val deadline: LocalDateTime? = null,
    val price: String = "",
    val total: String = ""
) : Serializable {
    val quantity: Double? get() = count.processingValue()?.takeIf { it > 0 }
    val amount: Double? get() = quantity?.let { price.processingValue()?.times(it) }

    fun withCount(text: String): WizardOutput {
        val updated = copy(count = text)
        return updated.copy(total = updated.amount?.moneyText().orEmpty())
    }

    fun withUnit(suffix: Suffix) = if (suffix == unit) this else copy(unit = suffix, price = "", total = "")

    fun ready(start: LocalDateTime): LocalDateTime? {
        if (!delayed) return null
        if (!relative) return deadline?.takeIf { it > start }
        val h = hours.ifEmpty { "0" }.toIntOrNull() ?: return null
        val m = minutes.ifEmpty { "0" }.toIntOrNull() ?: return null
        if (h < 0 || m !in 0..59 || h == 0 && m == 0) return null
        return start.plusHours(h.toLong()).plusMinutes(m.toLong()).takeIf { it.year <= 9999 }
    }

    fun error(start: LocalDateTime, rawNames: Set<String>): String? = when {
        title.isBlank() -> "Укажите название продукта"
        '/' in title || '\\' in title -> "Уберите косую черту из названия"
        title.trim().lowercase() in rawNames -> "Название продукта совпадает с сырьём"
        (!delayed || count.isNotBlank()) && quantity == null -> "Укажите количество больше нуля"
        quantity != null && unit == Suffix.NO -> "Выберите единицу измерения"
        delayed && ready(start) == null -> if (relative) "Укажите срок больше нуля и минуты от 0 до 59"
            else "Готовность должна быть позже начала переработки"
        else -> null
    }

    fun validPrice() = quantity == null || price.isBlank() && total.isBlank() ||
        price.processingValue() != null && total.processingValue() != null && amount?.isFinite() == true

    fun product(start: LocalDateTime): DomainRecyclingProduct {
        val whenReady = ready(start)
        return DomainRecyclingProduct(
            title = title.trim(), count = quantity ?: 0.0, countSuffix = unit,
            manualReceipt = delayed || quantity == null,
            useRelativeTime = delayed && relative,
            readyYear = whenReady?.year, readyMonth = whenReady?.monthValue,
            readyDay = whenReady?.dayOfMonth, readyHour = whenReady?.hour, readyMinute = whenReady?.minute,
            unitPrice = price.processingValue()?.takeIf { quantity != null }, idPT = 0
        )
    }
}

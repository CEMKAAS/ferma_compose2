package com.zaroslikov.fermacompose2.ui.project.sections.feed

import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun Double.exact(): String =
    if (isFinite()) toBigDecimal().stripTrailingZeros().toPlainString() else ""

internal fun Double.pretty(): String =
    if (isFinite()) toBigDecimal().setScale(5, RoundingMode.HALF_UP).stripTrailingZeros()
        .toPlainString().replace('.', ',') else "—"

internal fun Double.money(): String =
    if (isFinite()) toBigDecimal().setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',') else "—"

internal fun Double.percentText(): String =
    if (isFinite()) toBigDecimal().setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        .toPlainString().replace('.', ',') else "—"

private val percentInput = Regex("[0-9]*(?:[.,][0-9]{0,2})?")
internal fun String.isPercentInput(): Boolean = percentInput.matches(this)

internal fun String.number(): Double =
    trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0

/** Round cumulative boundaries so the visible percentages add up to exactly 100. */
private fun <K> Map<K, Double>.displayShares(): Map<K, String> {
    var cumulative = 0.0
    var previous = 0
    return mapValues { (_, ratio) ->
        cumulative += ratio
        val boundary = (cumulative * 10_000).roundToInt()
        val hundredths = boundary - previous
        previous = boundary
        (hundredths / 100.0).percentText()
    }
}

/** Native amounts survive a round trip, exact ratios survive resizing until a share is edited. */
internal data class FeedSplit<K>(
    val fields: Map<K, String> = emptyMap(),
    val percent: Boolean = false,
    val total: String = "",
    private val preserved: Map<K, Double>? = null,
    private val ratios: Map<K, Double>? = null
) {
    fun edit(key: K, text: String?): FeedSplit<K> {
        if (percent && text != null && !text.isPercentInput()) return this
        return copy(fields = if (text == null) fields - key else fields + (key to text),
            preserved = null, ratios = null)
    }

    fun without(key: K) = copy(
        fields = fields - key,
        preserved = preserved?.minus(key),
        ratios = ratios?.minus(key)
    )

    fun resize(value: String) = copy(total = value, preserved = null)

    fun equalShares(): FeedSplit<K> {
        if (!percent || fields.isEmpty()) return this
        val equal = fields.mapValues { 1.0 / fields.size }
        return copy(fields = equal.displayShares(), preserved = null, ratios = equal)
    }

    fun amounts(factor: (K) -> Double = { 1.0 }): Map<K, Double> {
        if (!percent) return fields.mapValues { it.value.number() }
        preserved?.let { return it }
        val kg = total.number()
        return fields.mapValues { (key, value) ->
            val kgPerUnit = factor(key)
            val mass = kg * (ratios?.get(key) ?: (value.number() / 100))
            if (kgPerUnit > 0) mass / kgPerUnit else 0.0
        }
    }

    // A small positive share can round to zero in the percentage field.
    fun hasValue(key: K) = (ratios?.get(key) ?: fields.getValue(key).number()) > 0.0

    fun valid(): Boolean = fields.isNotEmpty() && fields.keys.all(::hasValue) &&
        (!percent || total.number() > 0 && abs(fields.values.sumOf { it.number() } - 100.0) < 1e-8)

    fun toggle(factor: (K) -> Double = { 1.0 }): FeedSplit<K> {
        val amounts = amounts(factor)
        if (percent) return from(amounts)
        val mass = amounts.mapValues { (key, amount) -> amount * factor(key) }
        val sum = mass.values.sum()
        if (!sum.isFinite() || sum <= 0) return FeedSplit(fields.mapValues { "" }, true, preserved = amounts)
        val exactRatios = mass.mapValues { it.value / sum }
        return FeedSplit(exactRatios.displayShares(), true, sum.exact(), amounts, exactRatios)
    }

    companion object {
        fun <K> from(amounts: Map<K, Double>) = FeedSplit(amounts.mapValues { it.value.exact() })
    }
}

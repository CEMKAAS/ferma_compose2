package com.zaroslikov.desing.components.feature

import java.math.BigDecimal
import java.math.RoundingMode

private val decimal = Regex("(?:[0-9]+|[0-9]{1,3}(?:[ \u00A0\u202F][0-9]{3})+)(?:[.,][0-9]*)?")

private fun String.amount(): BigDecimal? {
    if (!decimal.matches(this)) return null
    val value = filterNot(Char::isWhitespace)
    return value.replace(',', '.').toBigDecimalOrNull()?.takeIf { it.toDouble().isFinite() }
}

fun String.isPositiveQuantity() = amount()?.signum() == 1

fun String.isPriceAmount() = amount() != null

private fun BigDecimal.displayNumber() = stripTrailingZeros().toPlainString().replace('.', ',')

// Округляем только результат. При смене количества всегда используем введённую сумму или цену.
fun calculatedUnitPrice(total: String, count: String): String {
    val quantity = count.amount()?.takeIf { it.signum() > 0 } ?: return ""
    val sum = total.amount() ?: return ""
    // У цены за грамм может быть больше двух знаков. Не показываем нулевую цену при платной партии.
    val scale = if (sum.signum() > 0 && sum < quantity.movePointLeft(2)) 9 else 2
    return sum.divide(quantity, scale, RoundingMode.HALF_UP).displayNumber()
}

fun calculatedTotal(price: String, count: String): String {
    val quantity = count.amount()?.takeIf { it.signum() > 0 } ?: return ""
    return price.amount()?.multiply(quantity)?.takeIf { it.toDouble().isFinite() }
        ?.setScale(2, RoundingMode.HALF_UP)?.displayNumber().orEmpty()
}

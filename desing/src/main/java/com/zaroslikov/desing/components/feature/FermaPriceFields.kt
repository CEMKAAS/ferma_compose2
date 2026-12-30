package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.zaroslikov.desing.R

/** [price] — введённое значение. Вторая часть события указывает, ввели ли цену за единицу. */
@Composable
fun FermaPriceFields(
    price: String,
    isPerUnit: Boolean,
    count: String,
    totalLabel: String,
    unitLabel: String?,
    onPriceChange: (String, Boolean) -> Unit,
    currency: String? = null,
    total: String = if (isPerUnit) calculatedTotal(price, count) else "",
    errorText: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    focusRequester: FocusRequester? = null,
    maxFractionDigits: Int = 2
) {
    val calculatedDescription = stringResource(R.string.price_calculated)

    @Composable
    fun AmountField(modifier: Modifier, perUnit: Boolean) {
        val manual = unitLabel == null || perUnit == isPerUnit
        val value = when {
            !enabled -> ""
            manual -> price
            perUnit -> calculatedUnitPrice(price, count)
            !count.isPositiveQuantity() || price.isBlank() -> ""
            else -> total
        }.filterNot(Char::isWhitespace)
        val calculated = !manual && value.isNotBlank()
        val label = if (perUnit) requireNotNull(unitLabel) else totalLabel
        FermaTextField(
            value = value,
            onValueChange = { input ->
                val digits = input.trim()
                val amount = if (digits.startsWith(',') || digits.startsWith('.')) "0$digits" else digits
                val decimalPlaces = amount.replace(',', '.').substringAfter('.', "").length
                if (amount != value && decimalPlaces <= maxFractionDigits &&
                    (amount.isEmpty() || amount.isPriceAmount())
                ) onPriceChange(amount.filterNot(Char::isWhitespace), perUnit)
            },
            modifier = modifier.semantics {
                contentDescription = label
                if (calculated) stateDescription = calculatedDescription
            },
            label = label,
            singleLineLabel = false,
            placeholder = if (enabled) stringResource(R.string.price_placeholder) else null,
            suffix = currency,
            enabled = enabled,
            readOnly = readOnly,
            isError = enabled && manual && errorText != null,
            errorText = errorText,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            calculated = calculated
        )
    }

    val firstFocus = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    if (unitLabel != null) {
        FermaFieldPair(
            first = { AmountField(it.then(firstFocus), perUnit = true) },
            second = { AmountField(it, perUnit = false) }
        )
    } else {
        AmountField(firstFocus, perUnit = false)
    }
}

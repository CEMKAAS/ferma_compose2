package com.zaroslikov.fermacompose2.ui.elements.TextField

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaPriceFields
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.toResId

@Composable
internal fun PriceFields(
    price: String,
    priceAll: String,
    isAutoPrice: Boolean,
    count: String,
    countSuffix: Suffix,
    priceSuffix: Suffix,
    isError: Boolean = false,
    onPriceChange: (String, Boolean) -> Unit,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    focusRequester: FocusRequester? = null,
    @StringRes totalLabelRes: Int = R.string.price_amount,
    @StringRes unitLabelRes: Int? = null,
    showUnitPrice: Boolean = true
) {
    val unit = if (countSuffix == Suffix.NO) Suffix.UNITS else countSuffix
    FermaPriceFields(
        price = price,
        isPerUnit = isAutoPrice,
        count = count,
        totalLabel = stringResource(totalLabelRes),
        unitLabel = when {
            !showUnitPrice -> null
            unitLabelRes != null -> stringResource(unitLabelRes)
            unit == Suffix.HEADS -> stringResource(DesingR.string.price_per_head)
            else -> stringResource(DesingR.string.price_per_unit, stringResource(unit.toResId()))
        },
        currency = stringResource(priceSuffix.toResId()),
        total = priceAll,
        errorText = if (isError) stringResource(R.string.error_no_count_sale) else null,
        onPriceChange = onPriceChange,
        enabled = enabled,
        readOnly = readOnly,
        focusRequester = focusRequester
    )
}

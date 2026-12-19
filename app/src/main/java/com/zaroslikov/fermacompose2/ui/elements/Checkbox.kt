package com.zaroslikov.fermacompose2.ui.elements

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.CheckboxTextIcon
import com.zaroslikov.desing.components.toOutlinedText
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.TextField.WeightOutlinedTextFieldNew

@Composable
fun AutoCalculateCheckbox(
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    @StringRes tooltipTextResAutoCal: Int,
    count: String,
    countSuffix: Suffix,
    price: String,
    priceSuffix: Suffix,
    priceAll: String,
) {
    Column {
        CheckboxTextIcon(
            modifier = if (isChecked) Modifier.toOutlinedText() else Modifier,
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            intTitle = R.string.checkbox_auto_calculate,
            isTooltipShow = true,
            intTooltip = tooltipTextResAutoCal
        )
        if (isChecked)
            SupportTotalCard(
                count = count,
                countSuffix = countSuffix,
                value = price,
                valueSuffix = priceSuffix,
                totalValue = priceAll,
            )
    }
}

@Composable
fun AutoWeightCheckbox(
    count: String,
    countSuffix: Suffix,
    weightAll: String,
    weight: String,
    onWeightChange: (String) -> Unit,
    suffix: Suffix,
    onSuffixChance: (Suffix) -> Unit,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    totalSuffix: Suffix? = null,
    suffixEnabled: Boolean = true,
    @StringRes tooltipTextResAutoCal: Int,
) {
    Column {
        CheckboxTextIcon(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            intTitle = R.string.checkbox_auto_weight,
            isTooltipShow = true,
            intTooltip = tooltipTextResAutoCal
        )
        if (isChecked) {
            WeightOutlinedTextFieldNew(
                value = weight,
                onValueChange = onWeightChange,
                suffix = suffix,
                onSuffixChange = onSuffixChance,
                suffixEnabled = suffixEnabled
            )
            Spacer(Modifier.padding(vertical = 4.dp))
            SupportTotalCard(
                titleRes = R.string.support_text_all_weight,
                count = count,
                countSuffix = countSuffix,
                value = weight,
                valueSuffix = suffix,
                totalValue = weightAll,
                totalSuffix = totalSuffix
            )
        }
    }
}

package com.zaroslikov.fermacompose2.ui.elements.сompositions.card

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.template.DomainTemplateTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.grey
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14

@Composable
fun InfoPatternCard(
    title: String?,
    count: String?,
    countSuffix: Suffix?,
    price: String? = null,
    priceAll: String? = null,
    priceSuffix: Suffix? = null,
    category: String?,
    buyer: String? = null,
    animalName: String? = null,
    writeOffStatus: Boolean? = null,
    note: String?
) {
    val priceSuffixString = priceSuffix?.let { stringResource(it.toResId()) } ?: ""
    CardFieldNew(
        elevation = 0.dp,
        containerColor = fermaColors.pick(ghostly_white, fermaColors.control)
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.template_qr_code_bottom_sheet_data_from_template),
                style = text_12,
                lineHeight = 16.sp,
                color = fermaColors.pick(grey, fermaColors.secondaryText)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                title?.let {
                    TitleWithValue(
                        titleRes = R.string.outlined_text_product,
                        value = it
                    )
                }
                FlowRow(
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.Top
                ) {
                    count?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_field_quantity,
                            value = it
                        )
                    }
                    countSuffix?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_suffix_full,
                            value = stringResource(it.toResId())
                        )
                    }
                    price?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_price,
                            value = "$it $priceSuffixString".trim()
                        )
                    }
                    priceAll?.let {
                        val value =
                            if (it != "0") "$it $priceSuffixString".trim()
                            else stringResource(R.string.word_calculated)
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_price_all,
                            value = value
                        )
                    }
                    writeOffStatus?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_status_write_off,
                            value = stringResource(
                                if (it) R.string.ration_button_own_needs
                                else R.string.ration_button_disposal
                            )
                        )
                    }
                    category?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_field_category,
                            value = it
                        )
                    }
                    buyer?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_buyer,
                            value = it
                        )
                    }
                    animalName?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_animals,
                            value = it
                        )
                    }
                    note?.let {
                        TitleWithValue(
                            modifier = Modifier.weight(1f),
                            titleRes = R.string.outlined_text_note,
                            value = it
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleWithValue(
    modifier: Modifier = Modifier,
    @StringRes titleRes: Int,
    value: String
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(titleRes),
            style = text_12,
            lineHeight = 16.sp,
            color = fermaColors.pick(grey, fermaColors.secondaryText)
        )
        Text(value, style = text_14, lineHeight = 20.sp, color = fermaColors.text)
    }
}
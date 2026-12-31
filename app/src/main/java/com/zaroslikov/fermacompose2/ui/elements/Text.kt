package com.zaroslikov.fermacompose2.ui.elements

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.GreenCard
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.errorLight
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.tertiaryLight
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.formatNumber
import com.zaroslikov.fermacompose2.supportFun.toConvertZero
import com.zaroslikov.fermacompose2.supportFun.toConvertZeroDouble
import com.zaroslikov.fermacompose2.supportFun.toResId

@Composable
fun TextColumn(
    @StringRes titleRes: Int,
    value: Double
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(titleRes),
            style = textBold_16
        )
        Text(
            text = stringResource(R.string.card_ruble_s, value.formatNumber()),
            style = textBold_16
        )
    }
}

@Composable
fun TextColumn(
    titleRes: String,
    value: Double
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = titleRes,
            textAlign = TextAlign.Center,
            style = textBold_16
        )
        Text(
            text = stringResource(R.string.card_ruble_s, value.formatNumber()),
            textAlign = TextAlign.Center,
            style = textBold_16
        )
    }
}

@Composable
fun TextBuildAnnotated(
    priceAll: String,
    count: String,
    @StringRes intRes: Int,
    suffix: Suffix = Suffix.RUBLE
) {
    val amount = (priceAll.toConvertZeroDouble() * count.toConvertZero()).formatNumber()
    Text(
        text = buildAnnotatedString {
            val suffixText = stringResource(suffix.toResId())
            val fullText =
                stringResource(intRes).format(amount, suffixText)

            val startIndex = fullText.indexOf(amount)
            val endIndex = startIndex + amount.length

            append(fullText)
            addStyle(
                style = SpanStyle(fontWeight = FontWeight.Bold),
                start = startIndex,
                end = endIndex
            )
        }
    )
}

/**
 * Карточка помогает показать какое итоговое значение
 * Используется как для автоцены и автовеса
 */
@Composable
fun SupportTotalCard(
    @StringRes titleRes: Int = R.string.support_text_all_price,
    count: String,
    countSuffix: Suffix,
    value: String,
    valueSuffix: Suffix,
    totalValue: String,
    totalSuffix: Suffix? = null
) {
    val countSuffixString = stringResource(countSuffix.toResId())
    val secondSuffixString = stringResource(valueSuffix.toResId())
    val totalSuffixString = stringResource(totalSuffix?.toResId() ?: valueSuffix.toResId())
    val countText = count.ifBlank { "-" }
    val priceText = value.ifBlank { "-" }

    GreenCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = text_14.copy(color = fermaColors.foreground(dark))
                )
                Text(
                    text = "$totalValue $totalSuffixString",
                    style = text_16.copy(color = fermaColors.foreground(green_2))
                )
            }
            Text(
                text = "$countText $countSuffixString" +
                        "× $priceText $secondSuffixString",
                style = text_12.copy(color = fermaColors.secondaryText)
            )
        }
    }
}

@Composable
private fun indicatorColor(isPlus: Boolean): Color =
    if (isPlus) fermaColors.pick(tertiaryLight, fermaColors.accent)
    else fermaColors.pick(errorLight, fermaColors.error)

@Composable
fun textBuildIndicatorsAnnotated(
    @StringRes intRes: Int,
    totalValue: String,
    suffix: String,
    price: Double? = null,
    buyer: String? = null,
    isPlus: Boolean,
    note: String
): AnnotatedString {
    return buildAnnotatedString {
        Log.i("Count", "lastValue: $price")
        val fullText = when {
            price != null && buyer != null -> stringResource(intRes).format(
                totalValue,
                suffix,
                price.formatNumber(),
                buyer
            )

            price != null -> stringResource(intRes).format(totalValue, suffix, price.formatNumber())
            else -> stringResource(intRes).format(totalValue, suffix)
        } + note

        val startIndex = fullText.indexOf(totalValue)
        val endIndex = startIndex + totalValue.length

        append(fullText)
        addStyle(
            style = SpanStyle(
                fontWeight = FontWeight.Bold,
                color = indicatorColor(isPlus)
            ),
            start = startIndex,
            end = endIndex
        )
    }
}

@Composable
fun textBuildIndicatorsAnnotated2(
    context: Context,
    @StringRes intRes: Int,
    totalValue: String,
    suffix: Suffix,
    isPlus: Boolean,
    note: String
): AnnotatedString {
    return buildAnnotatedString {
        val suffixText = context.getString(suffix.toResId())
        val fullText = context.getString(intRes).format(totalValue, suffixText) + note

        val startIndex = fullText.indexOf(totalValue)
        val endIndex = startIndex + totalValue.length

        append(fullText)
        addStyle(
            style = SpanStyle(
                fontWeight = FontWeight.Bold,
                color = indicatorColor(isPlus)
            ),
            start = startIndex,
            end = endIndex
        )
    }
}

@Composable
fun textBuildIndicatorsAnnotated3(
    context: Context,
    @StringRes intRes: Int,
    totalValue: String,
    suffix: Suffix,
    price: Double? = null,
    buyer: String? = null,
    isPlus: Boolean,
    note: String
): AnnotatedString {
    return buildAnnotatedString {
        val suffixText = context.getString(suffix.toResId())
        val fullText = when {
            price != null && buyer != null -> context.getString(intRes).format(
                totalValue,
                suffixText,
                price.formatNumber(),
                buyer
            )

            price != null -> context.getString(intRes)
                .format(totalValue, suffixText, price.formatNumber())

            else -> context.getString(intRes).format(totalValue, suffixText)
        } + note

        val startIndex = fullText.indexOf(totalValue)
        val endIndex = startIndex + totalValue.length

        append(fullText)
        addStyle(
            style = SpanStyle(
                fontWeight = FontWeight.Bold,
                color = indicatorColor(isPlus)
            ),
            start = startIndex,
            end = endIndex
        )
    }
}

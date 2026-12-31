@file:OptIn(ExperimentalMaterial3Api::class)

package com.zaroslikov.fermacompose2.ui.project.sections.animal.group

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.fermacompose2.R
import kotlinx.coroutines.launch

/** Оба значения необязательны. Остальные головы учитываются с неизвестным полом. */
@Composable
fun GroupSexCountFields(
    females: String,
    males: String,
    onFemalesChange: (String) -> Unit,
    onMalesChange: (String) -> Unit,
    isError: Boolean,
    @StringRes infoRes: Int = R.string.animal_group_sex_info,
    @StringRes errorRes: Int = R.string.animal_group_sex_error
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FermaFieldPair(
            first = { SexCountField(it, R.string.animal_group_females, infoRes, females, onFemalesChange) },
            second = { SexCountField(it, R.string.animal_group_males, infoRes, males, onMalesChange) }
        )
        if (isError) Text(stringResource(errorRes), style = text_12, color = fermaColors.error)
    }
}

@Composable
private fun SexCountField(
    modifier: Modifier,
    @StringRes labelRes: Int,
    @StringRes infoRes: Int,
    value: String,
    onValueChange: (String) -> Unit
) {
    val tooltip = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    FermaTextField(
        modifier = modifier,
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit)) },
        label = stringResource(labelRes),
        placeholder = stringResource(DesingR.string.field_number_hint),
        keyboardOptions = SEX_COUNT_KEYBOARD,
        trailingIcon = {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
                tooltip = { RichTooltip { Text(stringResource(infoRes), style = text_14) } },
                state = tooltip
            ) {
                IconButton(onClick = { scope.launch { tooltip.show() } }) {
                    Icon(
                        painter = painterResource(DesingR.drawable.icon_info),
                        contentDescription = stringResource(R.string.animal_group_sex_info_description),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    )
}

private val SEX_COUNT_KEYBOARD = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)

/** Самок и самцов вместе больше, чем голов в группе [total]. */
fun isSexSplitExceeding(total: Double, females: String, males: String): Boolean =
    (females.toIntOrNull() ?: 0) + (males.toIntOrNull() ?: 0) > total

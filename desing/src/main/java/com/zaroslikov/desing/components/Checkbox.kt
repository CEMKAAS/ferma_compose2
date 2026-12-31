package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.text_14
import kotlinx.coroutines.launch

@Composable
fun CustomCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    size: Dp = 24.dp
) {
    Checkbox(
        modifier = Modifier.size(size),
        checked = checked,
        onCheckedChange = { onCheckedChange(it) },
        enabled = enabled,
        colors = CheckboxDefaults.colors().copy(
            checkedBoxColor = fermaColors.pick(Color(0xFF030213), fermaColors.accent),
            checkedBorderColor = fermaColors.pick(Color(0xFF030213), fermaColors.accent)
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckboxTextIcon(
    modifier: Modifier = Modifier,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    @StringRes intTitle: Int,
    @StringRes intTooltip: Int? = null,
    onClick: (() -> Unit)? = null,
    isTooltipShow: Boolean = false
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()

    Row(
        modifier = modifier
            .clickable(enabled = enabled) { // клик по всей строке
                onCheckedChange(!checked)
            }
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CustomCheckbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled
            )
            Text(
                text = stringResource(id = intTitle),
            )
            if (onClick != null)
                IconButton(
                    onClick = onClick
                ) {
                    Icon(
                        painterResource(R.drawable.icon_info),
                        contentDescription = "Показать меню"
                    )
                }
        }

        if (isTooltipShow && intTooltip != null)
            TooltipBox(
                positionProvider = rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip {
                        Text(
                            text = stringResource(intTooltip),
                            style = text_14
                        )
                    }
                },
                state = tooltipState
            ) {
                IconButton(onClick = { scope.launch { tooltipState.show() } }) {
                    Icon(
                        painterResource(R.drawable.icon_info),
                        contentDescription = "Показать меню"
                    )
                }
            }
    }
}

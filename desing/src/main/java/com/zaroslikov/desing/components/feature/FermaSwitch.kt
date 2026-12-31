package com.zaroslikov.desing.components.feature

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.zaroslikov.desing.theme.fermaColors

/** Для включения одного параметра. В кликабельной строке обработчик остаётся у самой строки. */
@Composable
fun FermaSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = fermaColors.accent
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = fermaColors.onAccent,
            checkedTrackColor = accent,
            checkedBorderColor = accent,
            uncheckedThumbColor = FieldStyle.icon,
            uncheckedTrackColor = FieldStyle.track,
            uncheckedBorderColor = fermaColors.pick(Color(0xFFD6E1E2), fermaColors.border)
        )
    )
}

package com.zaroslikov.desing.components.feature

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.white

/** Для включения одного параметра. В кликабельной строке обработчик остаётся у самой строки. */
@Composable
fun FermaSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = green_shamrock
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = white,
            checkedTrackColor = accent,
            checkedBorderColor = accent,
            uncheckedThumbColor = FieldStyle.icon,
            uncheckedTrackColor = FieldStyle.track,
            uncheckedBorderColor = Color(0xFFD6E1E2)
        )
    )
}

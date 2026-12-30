package com.zaroslikov.desing.components.feature

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Парный ввод часов и минут сохраняет проверку диапазона и переход фокуса Material. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FermaTimeInput(state: TimePickerState, modifier: Modifier = Modifier) {
    TimeInput(
        state = state,
        modifier = modifier,
        shapes = TimePickerDefaults.shapes(timeFieldShape = FieldStyle.shape),
        colors = TimePickerDefaults.colors(
            timeSelectorSelectedContainerColor = FieldStyle.track,
            timeSelectorUnselectedContainerColor = FieldStyle.surface,
            timeSelectorSelectedContentColor = FieldStyle.value,
            timeSelectorUnselectedContentColor = FieldStyle.value
        )
    )
}

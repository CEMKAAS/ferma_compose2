package com.zaroslikov.todo.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.todo.R
import com.zaroslikov.todo.domain.model.parseTodoTime
import com.zaroslikov.todo.util.isoToMillis
import com.zaroslikov.todo.util.millisToIso
import com.zaroslikov.todo.util.timeToIso

/**
 * Диалог выбора даты. [value] и результат [onConfirm] — `yyyy-MM-dd`; пустой [value] — сегодня
 * не выделено, выбор начинается с текущего месяца.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoDatePickerDialog(
    value: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    accent: Color = fermaColors.accent,
    showModeToggle: Boolean = true
) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToMillis(value))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { onConfirm(millisToIso(it)) }
                    onDismiss()
                }
            ) {
                Text(text = stringResource(R.string.todo_ok), color = accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(DesingR.string.button_cancel), color = fermaColors.foreground(marengo))
            }
        }
    ) {
        DatePicker(state = pickerState, showModeToggle = showModeToggle)
    }
}

/** Диалог выбора времени (24 часа). [value] и результат [onConfirm] — `HH:mm`; пусто — 09:00. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoTimePickerDialog(
    value: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    accent: Color = fermaColors.accent
) {
    val initial = parseTodoTime(value)
    val pickerState = rememberTimePickerState(
        initialHour = initial?.hour ?: 9,
        initialMinute = initial?.minute ?: 0,
        is24Hour = true
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = fermaColors.card,
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(timeToIso(pickerState.hour, pickerState.minute))
                    onDismiss()
                }
            ) {
                Text(text = stringResource(R.string.todo_ok), color = accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(DesingR.string.button_cancel), color = fermaColors.foreground(marengo))
            }
        }
    )
}

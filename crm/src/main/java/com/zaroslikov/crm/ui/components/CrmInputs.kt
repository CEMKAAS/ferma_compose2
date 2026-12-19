package com.zaroslikov.crm.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zaroslikov.crm.R
import com.zaroslikov.crm.util.isoToDisplay
import com.zaroslikov.crm.util.isoToMillis
import com.zaroslikov.crm.util.millisToIso
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo

/**
 * Поле даты: только чтение, по тапу открывает `DatePickerDialog`.
 * [value] и результат [onValueChange] — `yyyy-MM-dd`, показывается `dd.MM.yyyy`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrmDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorText: String? = null
) {
    var showDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        FermaTextField(
            singleLineLabel = false,
            value = if (value.isEmpty()) "" else isoToDisplay(value),
            onValueChange = {},
            label = label,
            readOnly = true,
            isError = isError,
            errorText = errorText,
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = stringResource(R.string.crm_select_date)
                )
            }
        )
        // Перехватываем тап поверх поля: readOnly-поле само по себе диалог не откроет
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showDialog = true }
        )
    }

    if (showDialog) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToMillis(value))
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onValueChange(millisToIso(it)) }
                        showDialog = false
                    }
                ) {
                    Text(text = stringResource(R.string.crm_ok), color = green_shamrock)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(text = stringResource(DesingR.string.button_cancel), color = marengo)
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

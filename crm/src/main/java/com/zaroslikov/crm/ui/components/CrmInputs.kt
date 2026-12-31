package com.zaroslikov.crm.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.zaroslikov.crm.util.isoToMillis
import com.zaroslikov.crm.util.millisToIso
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.components.feature.formatFieldDate
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo

/**
 * Нажатие открывает календарь. Для [value] и [onValueChange] используется формат ISO.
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

    FermaTextField(
        modifier = modifier,
        singleLineLabel = false,
        value = formatFieldDate(value),
        onValueChange = {},
        label = label,
        placeholder = stringResource(R.string.crm_select_date),
        isError = isError,
        errorText = errorText,
        fieldIcon = FermaFieldIcon.Date,
        onClick = { showDialog = true }
    )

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
                    Text(text = stringResource(R.string.crm_ok), color = fermaColors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(text = stringResource(DesingR.string.button_cancel), color = fermaColors.foreground(marengo))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

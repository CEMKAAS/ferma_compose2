package com.zaroslikov.crm.ui.tasks

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.crm.R
import com.zaroslikov.crm.domain.model.DomainCrmClient
import com.zaroslikov.crm.ui.components.CrmBottomSheet
import com.zaroslikov.crm.ui.components.CrmDatePickerField
import com.zaroslikov.crm.util.today
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.text_16

/**
 * Лист создания задачи: название (обязательно), срок (по умолчанию сегодня),
 * клиент из [clients] (необязательно) и заметка. Используется на экране задач и на дашборде;
 * у карточки клиента свой лист — клиент там уже известен.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrmTaskSheet(
    clients: List<DomainCrmClient>,
    onDismiss: () -> Unit,
    onSave: (title: String, dueDate: String, clientId: Long?, note: String) -> Unit,
    initialClientId: Long? = null
) {
    var title by rememberSaveable { mutableStateOf("") }
    var titleError by rememberSaveable { mutableStateOf(false) }
    var dueDate by rememberSaveable { mutableStateOf(today()) }
    var clientId by rememberSaveable { mutableStateOf(initialClientId) }
    var note by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }

    val noClient = stringResource(R.string.crm_no_client)
    val clientName = clients.firstOrNull { it.id == clientId }?.name ?: noClient

    CrmBottomSheet(title = stringResource(R.string.crm_new_task), onDismiss = onDismiss) {
        FermaTextField(
            singleLineLabel = false,
            value = title,
            onValueChange = {
                title = it
                titleError = false
            },
            label = stringResource(R.string.crm_field_task_title),
            placeholder = stringResource(DesingR.string.field_enter_name),
            isError = titleError,
            errorText = stringResource(R.string.crm_error_title_empty)
        )
        CrmDatePickerField(
            value = dueDate,
            onValueChange = { dueDate = it },
            label = stringResource(R.string.crm_field_due_date)
        )
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            FermaTextField(
                singleLineLabel = false,
                value = clientName,
                onValueChange = {},
                label = stringResource(R.string.crm_field_client),
                readOnly = true,
                fieldIcon = FermaFieldIcon.Dropdown,
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(14.dp),
                containerColor = fermaColors.card
            ) {
                DropdownMenuItem(
                    text = { Text(text = noClient, style = text_16, color = fermaColors.text) },
                    onClick = {
                        clientId = null
                        expanded = false
                    }
                )
                clients.forEach { client ->
                    DropdownMenuItem(
                        text = { Text(text = client.name, style = text_16, color = fermaColors.text) },
                        onClick = {
                            clientId = client.id
                            expanded = false
                        }
                    )
                }
            }
        }
        FermaTextField(
            singleLineLabel = false,
            value = note,
            onValueChange = { note = it },
            label = stringResource(R.string.crm_note),
            placeholder = stringResource(DesingR.string.field_add_details),
            singleLine = false,
            minLines = 3
        )
        Button(
            onClick = {
                if (title.isBlank()) titleError = true
                else onSave(title, dueDate, clientId, note)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = fermaColors.pick(green_6, fermaColors.accent),
                contentColor = fermaColors.onAccent
            )
        ) {
            Text(text = stringResource(R.string.crm_save), style = textBold_16)
        }
    }
}

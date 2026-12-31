package com.zaroslikov.fermacompose2.ui.elements.AlertDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.AlertDialogStandard
import com.zaroslikov.desing.components.modifierDialogScreen
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_15
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.textBold_16
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextSexNew

@Composable
fun AlertDialogGroupToSolo(
    sex: Boolean,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
    onUpdateSex: (Boolean) -> Unit
) {
    val focusManager = LocalFocusManager.current
    AlertDialogStandard(
        titleRes = R.string.alert_dialog_info_group_to_solo_text,
        iconRes = R.drawable.baseline_pets_24,
        titleBackgroundColor = fermaColors.container(green_15),
        onDismissRequest = onDismissRequest,
        onClick = {
            focusManager.clearFocus()
            onSave()
            onDismissRequest()
        },
        colors = listOf(Color(0xFF00A63E), Color(0xFF009966)),
        textButtonRes = R.string.button_text_edit
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.alert_dialog_group_to_solo_text),
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
            OutlinedTextSexNew(
                value = sex,
                onValueChange = {
                    onUpdateSex(it)
                },
                isBorderCard = false
            )
        }
    }
}

// возможно пригодится для запроса на удаление
@Composable
fun AlertDialogArchiveAnimal(
    onConfirmation: () -> Unit,
    onArchiveClick: () -> Unit,
) {
    AlertDialog(
        icon = {
            Icon(
                painterResource(DesingR.drawable.baseline_archive_24),
                contentDescription = "Example Icon"
            )
        },
        title = {
            Text(text = stringResource(R.string.alert_dialog_title_archive_animal))
        },
        text = {
            Column {
                Text(text = stringResource(R.string.alert_dialog_info_archive_animal_text))
            }
        },
        onDismissRequest = onConfirmation,
        dismissButton = {
            TextButton(
                onClick = onConfirmation
            ) {
                Text(stringResource(R.string.button_text_cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onArchiveClick()
                    onConfirmation()
                }
            ) {
                Text(stringResource(DesingR.string.button_archive))
            }
        }
    )
}

@Composable
fun AlertDialogAni(
    icon: Painter,
    title: String,
    titleButton: String,
    onDismissClick: () -> Unit,
    onConfirmationClick: () -> Unit,
    content: @Composable () -> Unit,
    isScroll: Boolean = true
) {
    val focusManager = LocalFocusManager.current
    AlertDialog(
        icon = {
            Icon(
                icon,
                contentDescription = title
            )
        },
        title = {
            Text(
                text = title,
                style = textBold_16
            )
        },
        text = {
            Column(modifier = Modifier.modifierDialogScreen(isScroll)) {
                content()
            }
        },
        onDismissRequest = onDismissClick,
        dismissButton = {
            TextButton(
                onClick = onDismissClick
            ) {
                Text(stringResource(R.string.button_text_cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    focusManager.clearFocus()
                    onConfirmationClick()
                }
            ) {
                Text(titleButton)
            }
        }
    )
}

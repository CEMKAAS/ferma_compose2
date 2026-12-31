package com.zaroslikov.fermacompose2.ui.project.sections.animal.indicators.count

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.red_3
import com.zaroslikov.desing.theme.red_4
import com.zaroslikov.desing.theme.red_5
import com.zaroslikov.desing.components.AlertDialogStandard
import com.zaroslikov.desing.theme.text_14


@Composable
fun AlertDialogWarningAnimal(
    onDismissRequest: () -> Unit,
    onConfirmationClick: () -> Unit,
    textWarning: String
) {
    AlertDialogStandard(
        titleRes = R.string.animal_count_screen_warning_title,
        iconRes = R.drawable.outline_info_24,
        titleBackgroundColor = fermaColors.container(red_3),
        onDismissRequest = onDismissRequest,
        onClick = {
            onConfirmationClick()
            onDismissRequest()
        },
        colors = listOf(red_4, red_5),
        textButtonRes = DesingR.string.button_text_take
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp)
        ) {
            Text(
                text = textWarning,
                style = text_14,
                color = fermaColors.foreground(marengo)
            )
        }
    }
}
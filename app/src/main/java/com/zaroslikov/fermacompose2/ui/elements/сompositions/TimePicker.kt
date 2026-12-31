package com.zaroslikov.fermacompose2.ui.elements.сompositions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.theme.ghostly_white
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.components.AlertDialogStandard
import com.zaroslikov.fermacompose2.supportFun.formatterTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
/** [onDismiss] — отмена без выбора; если не задан, отмена возвращает исходное [time] в [showDialog]. */
fun TimePicker(time: String, onDismiss: (() -> Unit)? = null, showDialog: (String) -> Unit) {

    val timeList = time.split(":")
    val timeState = rememberTimePickerState(
        initialHour = timeList[0].toInt(),
        initialMinute = timeList[1].toInt()
    )
    AlertDialogStandard(
        titleRes = R.string.time_picker_title,
        iconRes = R.drawable.baseline_access_time_24,
        titleBackgroundColor = fermaColors.pick(ghostly_white, fermaColors.control),
        onDismissRequest = { onDismiss?.invoke() ?: showDialog(time) },
        onClick = { showDialog(formatterTime(timeState.hour, timeState.minute)) },
        colors = listOf(green_6, green_shamrock),
        textButtonRes = DesingR.string.button_text_take
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TimePicker(
                state = timeState, colors = TimePickerDefaults.colors().copy(
                    clockDialColor = fermaColors.control,
                    containerColor = fermaColors.pick(ghostly_white, fermaColors.card)
                )
            )
        }
    }
}
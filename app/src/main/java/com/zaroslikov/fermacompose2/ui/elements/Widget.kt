package com.zaroslikov.fermacompose2.ui.elements

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.fermacompose2.R

@Composable
fun WidgetNote(
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    textState: MutableState<String?>,
    onInputFinished: () -> Unit = {}
) {
    var wasFocused by remember { mutableStateOf(false) }
    FermaTextField(
        value = textState.value.orEmpty(),
        onValueChange = { textState.value = it },
        label = stringResource(R.string.outlined_text_note),
        placeholder = stringResource(DesingR.string.field_add_details),
        singleLine = false,
        minLines = 3,
        readOnly = readOnly,
        modifier = modifier.onFocusChanged {
            if (wasFocused && !it.isFocused) onInputFinished()
            wasFocused = it.isFocused
        }
    )
}

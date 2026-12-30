package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import com.zaroslikov.desing.theme.green_shamrock

/** Редактирование текста непосредственно в строке списка, без второй рамки внутри строки. */
@Composable
fun FermaInlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    readOnly: Boolean = false,
    textStyle: TextStyle = FieldStyle.valueStyle,
    cursorBrush: Brush = SolidColor(green_shamrock),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    placeholder: String? = null
) {
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier, singleLine = singleLine, readOnly = readOnly,
        textStyle = textStyle, cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        decorationBox = { inner ->
            Box {
                if (value.isEmpty() && !placeholder.isNullOrEmpty()) {
                    Text(placeholder, style = textStyle, color = FieldStyle.hint)
                }
                inner()
            }
        }
    )
}

/** Вариант для строк, где экран управляет выделением текста и позицией курсора. */
@Composable
fun FermaInlineTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    readOnly: Boolean = false,
    textStyle: TextStyle = FieldStyle.valueStyle,
    cursorBrush: Brush = SolidColor(green_shamrock),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier, singleLine = singleLine, readOnly = readOnly,
        textStyle = textStyle, cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions
    )
}

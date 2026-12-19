package com.zaroslikov.desing.components.feature

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.error_base
import com.zaroslikov.desing.theme.gray_7
import com.zaroslikov.desing.theme.gray_8
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.green_8
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.white

/** Поле ввода с подписью, ошибкой под полем и необязательной иконкой слева. */
@Composable
fun FermaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorText: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true,
    singleLineLabel: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        // Одна строка: в узком поле (время рядом с датой) подпись иначе переносится и поле растёт
        label = {
            if (singleLineLabel) Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Text(text = label)
        },
        placeholder = placeholder?.let { { Text(text = it, color = gray_7) } },
        leadingIcon = leadingIcon?.let { { Icon(imageVector = it, contentDescription = null) } },
        trailingIcon = trailingIcon,
        isError = isError,
        supportingText = if (isError && errorText != null) {
            { Text(text = errorText) }
        } else null,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        readOnly = readOnly,
        enabled = enabled,
        textStyle = text_16,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = green_6,
            unfocusedBorderColor = gray_8,
            focusedLabelColor = green_shamrock,
            cursorColor = green_shamrock,
            focusedLeadingIconColor = green_shamrock,
            unfocusedLeadingIconColor = marengo,
            errorBorderColor = error_base,
            errorLabelColor = error_base,
            errorSupportingTextColor = error_base,
            focusedContainerColor = white,
            unfocusedContainerColor = white,
            errorContainerColor = white,
            disabledTextColor = black_2,
            disabledContainerColor = white,
            disabledBorderColor = gray_8,
            disabledLabelColor = marengo,
            disabledTrailingIconColor = marengo
        )
    )
}

/** В компактном режиме убираем галочку и уменьшаем подпись до ширины сегмента. */
@Composable
fun FermaSegmentedButtons(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = green_8,
        activeContentColor = green_shamrock,
        activeBorderColor = green_6,
        inactiveContainerColor = white,
        inactiveContentColor = marengo,
        inactiveBorderColor = gray_8
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            val shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
            if (compact) {
                SegmentedButton(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    shape = shape,
                    colors = colors,
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text(
                        text = option,
                        style = text_14,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = text_14.fontSize)
                    )
                }
            } else {
                SegmentedButton(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    shape = shape,
                    colors = colors
                ) {
                    Text(text = option, style = text_14, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

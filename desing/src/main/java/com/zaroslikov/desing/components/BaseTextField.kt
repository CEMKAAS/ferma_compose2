package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.components.feature.ClearFieldButton
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.components.feature.FieldStyle

/** Адаптер для форм, которые передают подписи и единицы измерения в виде ресурсов. */
@Composable
fun BaseOutlinedTextNew(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes suffixRes: Int? = null,
    onClick: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    isError: Boolean = false,
    isErrorSlash: Boolean = false,
    @DrawableRes leadingIconRes2: Int? = null,
    leadingIconColor2: Color = FieldStyle.icon,
    @DrawableRes leadingIconRes: Int? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    @StringRes labelIntRes: Int? = null,
    @StringRes intResSup: Int,
    @StringRes intResError: Int = R.string.error_missing_quantity,
    errorText: String? = null,
    showDropdown: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLength: Int? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    isNecessarily: Boolean = false,
    focusRequester: FocusRequester? = null,
    focusManager: FocusManager = LocalFocusManager.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActionFocus = KeyboardActionFocus.DOWN,
    fieldIcon: FermaFieldIcon? = null
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val label = labelIntRes?.let { stringResource(it) + if (isNecessarily) "*" else "" }.orEmpty()
    // Сохраняем значимые значки (пол, тип, источник) и поля без текстовой подписи.
    val icon = leadingIconRes2 ?: leadingIconRes?.takeIf { label.isEmpty() }
    val clear = onClear?.takeIf {
        enabled && value.isNotBlank() && (focused || readOnly)
    }
    FermaTextField(
        value = value,
        onValueChange = { onValueChange(if (maxLength == null) it else it.take(maxLength)) },
        label = label,
        modifier = if (focusRequester == null) modifier else modifier.focusRequester(focusRequester),
        isError = isError || isErrorSlash,
        errorText = when {
            isErrorSlash -> stringResource(R.string.field_error_slash)
            isError -> errorText ?: stringResource(intResError)
            else -> null
        },
        placeholder = stringResource(intResSup),
        leadingContent = icon?.let { id ->
            { Icon(painterResource(id), null, Modifier.size(20.dp), tint = leadingIconColor2) }
        },
        trailingIcon = clear?.let { { ClearFieldButton(onClear = it) } },
        fieldIcon = fieldIcon ?: if (showDropdown) FermaFieldIcon.Dropdown else null,
        suffix = suffixRes?.let { stringResource(it) },
        onClick = onClick,
        singleLine = singleLine,
        minLines = minLines,
        readOnly = readOnly,
        enabled = enabled,
        fontSize = fontSize,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions.toFocus(focusManager),
        interactionSource = source
    )
}

/** Короткие числовые ячейки таблицы инкубатора. Подпись находится в шапке столбца. */
@Composable
fun FermaNumberCell(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean = false,
    maxLength: Int = 5
) {
    FermaTextField(
        value = value,
        onValueChange = { onValueChange(it.take(maxLength)) },
        modifier = modifier.padding(horizontal = 2.dp),
        label = "",
        readOnly = readOnly,
        textAlign = TextAlign.Center,
        keyboardOptions = keyboardOptionsNextNumber()
    )
}

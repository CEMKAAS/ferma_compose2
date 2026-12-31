package com.zaroslikov.desing.components.feature

import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.alabaster
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.green_4
import com.zaroslikov.desing.theme.nunitoWithWeights
import com.zaroslikov.desing.theme.red_11
import com.zaroslikov.desing.theme.text_12
import com.zaroslikov.desing.theme.text_16

enum class FermaFieldIcon(@DrawableRes internal val drawable: Int) {
    Dropdown(R.drawable.icon_field_chevron),
    Date(R.drawable.icon_field_calendar),
    Time(R.drawable.icon_field_clock)
}

internal object FieldStyle {
    val shape = RoundedCornerShape(14.dp)
    val surface: Color
        @Composable get() = fermaColors.pick(Color(0xFFF6F8F9), fermaColors.control)
    val value: Color
        @Composable get() = fermaColors.pick(Color(0xFF19262A), fermaColors.text)
    val label: Color
        @Composable get() = fermaColors.pick(Color(0xFF5D696E), fermaColors.secondaryText)
    val placeholder: Color
        @Composable get() = fermaColors.pick(Color(0xFF66747A), fermaColors.secondaryText)
    val accent: Color
        @Composable get() = fermaColors.pick(Color(0xFF00785F), fermaColors.accent)
    val error: Color
        @Composable get() = fermaColors.pick(Color(0xFFB73543), fermaColors.error)
    val disabled: Color
        @Composable get() = fermaColors.pick(Color(0xFF839096), fermaColors.inactive)
    val hint: Color
        @Composable get() = fermaColors.pick(Color(0xFF616873), fermaColors.secondaryText)
    val icon: Color
        @Composable get() = fermaColors.pick(Color(0xFF586C73), fermaColors.secondaryText)
    val track: Color
        @Composable get() = fermaColors.pick(Color(0xFFEDF2F3), fermaColors.control)
    val labelStyle: TextStyle
        @Composable get() = text_12.copy(
            fontFamily = nunitoWithWeights, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Normal
        )
    val valueStyle: TextStyle
        @Composable get() = text_16.copy(
            fontFamily = nunitoWithWeights, lineHeight = 20.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold
        )
}

/**
 * Подпись и подсказка видны одновременно. Для выбора из диалога передаётся [onClick],
 * для выпадающего списка — [readOnly] и menuAnchor в [modifier].
 */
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
    singleLineLabel: Boolean = true,
    onClick: (() -> Unit)? = null,
    fieldIcon: FermaFieldIcon? = null,
    maxLines: Int = Int.MAX_VALUE,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    interactionSource: MutableInteractionSource? = null,
    expanded: Boolean = !singleLine && minLines > 1,
    suffix: String? = null,
    textColor: Color = Color.Unspecified,
    onClickLabel: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    calculated: Boolean = false,
    search: Boolean = false,
    compactSearch: Boolean = false
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val highlight = enabled && calculated && !isError && value.isNotBlank()
    val surface = when {
        !enabled -> fermaColors.pick(Color(0xFFEFF2F3), fermaColors.card)
        isError -> fermaColors.pick(Color(0xFFFFF0EE), fermaColors.container(red_11))
        highlight -> fermaColors.pick(Color(0xFFE5F7F1), fermaColors.container(green_4))
        focused -> fermaColors.pick(Color(0xFFEAF7F3), fermaColors.container(alabaster))
        search -> fermaColors.pick(Color(0xFFF7F9FA), fermaColors.control)
        else -> FieldStyle.surface
    }
    val iconColor = when {
        !enabled -> FieldStyle.disabled
        isError -> FieldStyle.error
        highlight -> FieldStyle.accent
        search -> FieldStyle.icon
        else -> FieldStyle.label
    }
    val labelColor = if (focused && enabled && !isError) FieldStyle.accent else iconColor
    val compact = search && compactSearch
    val minHeight = when {
        expanded -> 110.dp
        search -> 48.dp
        else -> 58.dp
    }
    val message = if (isError) errorText else supportingText
    val enlarged = LocalDensity.current.fontScale > 1f
    val canWrap = singleLine && label.isNotEmpty() &&
        (fieldIcon == FermaFieldIcon.Dropdown || enlarged) &&
        (keyboardOptions.keyboardType == KeyboardType.Text || keyboardOptions.keyboardType == KeyboardType.Unspecified)
    // Вне фокуса показываем длинную строку целиком. При вводе сохраняем обработку Enter и Tab.
    val wrapValue = canWrap && !focused
    val valueSize = when {
        fontSize.isSpecified -> fontSize
        search -> 14.sp
        else -> 16.sp
    }
    val valueStyle = FieldStyle.valueStyle.copy(
        color = when {
            !enabled -> FieldStyle.disabled
            isError -> FieldStyle.value
            highlight -> FieldStyle.accent
            else -> textColor.takeOrElse { FieldStyle.value }
        },
        fontSize = valueSize,
        lineHeight = if (valueSize.isSp && valueSize > 16.sp) valueSize * 1.25f else 20.sp,
        textAlign = textAlign
    )
    val fieldModifier = modifier.fillMaxWidth().then(
        if (isError && errorText != null) Modifier.semantics { error(errorText) } else Modifier
    )
    val decoration: @Composable (@Composable () -> Unit) -> Unit = { inner ->
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (compact) Modifier.height(48.dp).padding(vertical = 4.dp)
                        else Modifier.heightIn(min = minHeight)
                    )
                    .clip(FieldStyle.shape)
                    .background(surface)
                    .then(if (onClick != null) Modifier.indication(source, LocalIndication.current) else Modifier)
                    .padding(
                        start = when {
                            textAlign == TextAlign.Center -> 2.dp
                            search -> 12.dp
                            else -> 13.dp
                        },
                        end = if (trailingIcon != null || textAlign == TextAlign.Center) 2.dp else 13.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompositionLocalProvider(LocalContentColor provides iconColor) {
                    if (leadingContent != null) leadingContent()
                    else if (leadingIcon != null) Icon(leadingIcon, null, Modifier.size(if (search) 24.dp else 20.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .align(if (expanded) Alignment.Top else Alignment.CenterVertically)
                            .then(
                                if (compact) Modifier
                                else Modifier.padding(top = 7.dp, bottom = if (label.isEmpty()) 7.dp else 9.dp)
                            ),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                style = FieldStyle.labelStyle,
                                color = labelColor,
                                maxLines = if (singleLineLabel && !enlarged) 1 else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                if (value.isEmpty() && !placeholder.isNullOrEmpty() &&
                                    placeholder != label && placeholder != message
                                ) {
                                    Text(
                                        text = placeholder,
                                        color = if (enabled) FieldStyle.placeholder else FieldStyle.disabled,
                                        style = valueStyle.copy(
                                            fontSize = if (search) 14.sp else 15.sp,
                                            fontWeight = FontWeight.Normal
                                        ),
                                        maxLines = when {
                                            !singleLine -> maxLines
                                            label.isEmpty() -> 1
                                            else -> 3
                                        },
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                            if (!suffix.isNullOrEmpty()) {
                                Text(text = suffix, style = FieldStyle.valueStyle, color = iconColor)
                            }
                        }
                    }
                    if (trailingIcon != null) trailingIcon()
                    else if (fieldIcon != null) {
                        Icon(
                            painter = painterResource(fieldIcon.drawable),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    } else if (enabled && isError && suffix.isNullOrEmpty()) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (!message.isNullOrEmpty()) {
                Text(
                    text = message,
                    modifier = Modifier.padding(start = 13.dp, top = 4.dp, end = 13.dp),
                    style = FieldStyle.labelStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isError || !enabled) iconColor else FieldStyle.label
                )
            }
        }
    }

    if (onClick != null || readOnly) {
        // Вычисляемые значения могут переноситься и не участвуют в обходе полей клавиатурой.
        Box(
            fieldModifier
                .then(
                    when {
                        onClick != null -> Modifier.clickable(
                            enabled = enabled, role = Role.Button, onClickLabel = onClickLabel,
                            interactionSource = source, indication = null, onClick = onClick
                        )
                        fieldIcon != null -> Modifier.focusable(enabled, source)
                        else -> Modifier
                    }
                )
                .semantics(mergeDescendants = true) { if (!enabled) disabled() }
        ) {
            decoration {
                Text(
                    text = visualTransformation.filter(AnnotatedString(value)).text,
                    style = valueStyle.copy(lineBreak = LineBreak.Heading),
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        BasicTextField(
            value = value,
            onValueChange = { input ->
                onValueChange(if (canWrap) input.replace('\n', ' ').replace('\r', ' ') else input)
            },
            modifier = fieldModifier,
            textStyle = valueStyle,
            singleLine = singleLine && !wrapValue,
            minLines = if (singleLine) 1 else minLines,
            maxLines = when {
                wrapValue -> minOf(3, maxLines)
                singleLine -> 1
                else -> maxLines
            },
            enabled = enabled,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = source,
            cursorBrush = SolidColor(FieldStyle.accent),
            decorationBox = decoration
        )
    }
}

@Composable
fun FermaFieldIconButton(
    icon: FermaFieldIcon,
    description: String,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon.drawable), description, Modifier.size(20.dp))
    }
}

@Composable
internal fun ClearFieldButton(description: String = stringResource(R.string.field_clear), onClear: () -> Unit) {
    IconButton(onClick = onClear) {
        Icon(Icons.Default.Clear, description, Modifier.size(20.dp))
    }
}

@Composable
fun FermaSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    FermaTextField(
        value = value,
        onValueChange = onValueChange,
        label = "",
        placeholder = placeholder,
        modifier = modifier.semantics { contentDescription = placeholder },
        leadingIcon = Icons.Outlined.Search,
        search = true,
        compactSearch = compact,
        trailingIcon = if (value.isNotEmpty()) {
            { ClearFieldButton(stringResource(R.string.field_clear_search)) { onValueChange("") } }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
    )
}

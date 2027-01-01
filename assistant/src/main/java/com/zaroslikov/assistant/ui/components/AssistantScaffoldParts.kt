package com.zaroslikov.assistant.ui.components

import com.zaroslikov.assistant.BuildConfig
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.ui.theme.assistantAccent
import com.zaroslikov.assistant.ui.theme.assistantAccentContainer
import com.zaroslikov.assistant.ui.theme.textBold_16
import com.zaroslikov.assistant.ui.theme.textBold_18
import com.zaroslikov.assistant.ui.theme.textBold_20
import com.zaroslikov.assistant.ui.theme.text_12
import com.zaroslikov.assistant.ui.theme.text_14
import com.zaroslikov.assistant.ui.theme.text_16
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.components.feature.FermaCard

/**
 * Верхняя панель помощника: заголовок с подзаголовком по центру, «назад» слева,
 * кнопка меню справа. [menuContent] рисуется рядом с кнопкой — туда кладётся `DropdownMenu`,
 * чтобы он открывался под ней.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantTopBar(
    title: String,
    subtitle: String?,
    navigateBack: () -> Unit,
    onMenuClick: () -> Unit,
    menuContent: @Composable () -> Unit
) {
    CenterAlignedTopAppBar(
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    style = textBold_20,
                    color = fermaColors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    val largeText = LocalDensity.current.fontScale > 1f
                    Text(
                        text = subtitle,
                        style = text_12,
                        color = fermaColors.secondaryText,
                        textAlign = if (largeText) TextAlign.Center else null,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = navigateBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.assistant_back),
                    tint = fermaColors.text
                )
            }
        },
        actions = {
            Box {
                IconButton(onClick = onMenuClick) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.assistant_menu),
                        tint = fermaColors.text
                    )
                }
                menuContent()
            }
        },
        // Отступ под статус-бар уже даёт внешний Scaffold проекта — иначе он удваивается
        windowInsets = WindowInsets(0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = fermaColors.background,
            scrolledContainerColor = fermaColors.background
        )
    )
}

/** Выпадающее меню помощника. */
@Composable
fun AssistantMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onHelp: () -> Unit,
    dialogEnabled: Boolean,
    onVoiceDialog: () -> Unit,
    onPacks: () -> Unit,
    basicTrial: Boolean,
    canChangeTrial: Boolean,
    onChangeTrial: () -> Unit,
    onClear: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = fermaColors.card
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.assistant_menu_help),
                    style = text_14,
                    color = fermaColors.text
                )
            },
            onClick = onHelp,
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = fermaColors.foreground(marengo)
                )
            }
        )
        if (BuildConfig.DEBUG) DropdownMenuItem(
            text = {
                Text(stringResource(if (basicTrial) R.string.assistant_all_commands else R.string.assistant_basic_commands),
                    style = text_14)
            },
            enabled = canChangeTrial,
            onClick = onChangeTrial,
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) }
        )
        if (BuildConfig.DEBUG) DropdownMenuItem(
            text = { Text(stringResource(R.string.assistant_voice_dialog), style = text_14) },
            enabled = dialogEnabled,
            onClick = onVoiceDialog,
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = fermaColors.foreground(marengo)) }
        )
        if (BuildConfig.DEBUG) DropdownMenuItem(
            text = { Text(stringResource(R.string.assistant_packs), style = text_14, color = fermaColors.text) },
            onClick = onPacks,
            leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = fermaColors.foreground(marengo)) }
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.assistant_menu_clear),
                    style = text_14,
                    color = fermaColors.error
                )
            },
            onClick = onClear,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = fermaColors.error
                )
            }
        )
    }
}

/** Карточка ответа с интервалом между блоками данных и действиями. */
@Composable
fun AssistantCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    FermaCard(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** Круглый аватар помощника со «звёздочками» ИИ. */
@Composable
fun AssistantAvatar(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(assistantAccentContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = assistantAccent,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

/** Подтверждение необратимого действия; кнопка подтверждения — красная. */
@Composable
fun AssistantConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = fermaColors.card,
        title = { Text(text = title, style = textBold_18, color = fermaColors.text) },
        text = { Text(text = text, style = text_16, color = fermaColors.secondaryText) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = confirmText, style = textBold_16, color = fermaColors.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.assistant_cancel),
                    style = textBold_16,
                    color = fermaColors.foreground(marengo)
                )
            }
        }
    )
}

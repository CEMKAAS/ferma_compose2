package com.zaroslikov.desing.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.green_shamrock
import com.zaroslikov.desing.theme.price_green

@Composable
fun ButtonPanel(
    isEntry: Boolean,
    isIndicatorsValue: Boolean = false,
    @StringRes entryButton: Int,
    onClickInsert: () -> Unit,
    onClickUpdate: () -> Unit,
    onClickDelete: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    if (isEntry)
        ButtonStandart(
            intRes = entryButton,
            onClick = {
                focusManager.clearFocus()
                onClickInsert()
            }
        )
    else {
        ButtonRefresh {
            focusManager.clearFocus()
            onClickUpdate()
        }
        if (!isIndicatorsValue)
            ButtonDelete { onClickDelete() }
    }
}

@Composable
fun ButtonPanelNew(
    modifier: Modifier = Modifier,
    isEntry: Boolean,
    enable: Boolean,
    colors: List<Color>,
    onClickInsert: () -> Unit,
    onClickUpdate: () -> Unit,
    onClickClose: () -> Unit
) {
    val (text, onClick) = if (isEntry) R.string.button_add to onClickInsert
    else R.string.button_save to onClickUpdate
    Box(modifier = modifier.background(fermaColors.card)) {
        HorizontalDivider(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(1f),
            thickness = 1.dp,
            color = fermaColors.pick(gray_6, fermaColors.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CloseButton(
                text = R.string.button_cancel,
                onClick = onClickClose,
                modifier = Modifier.weight(1f)
            )
            GradientButton(
                text = stringResource(text),
                onClick = onClick,
                enabled = enable,
                modifier = Modifier.weight(1f),
                colors = colors
            )
        }
    }
}

@Composable
fun ButtonPanelDetailNew(
    modifier: Modifier,
    colors: List<Color> = listOf(price_green, green_shamrock),
    enabled: Boolean = true,
    onClickUpdate: () -> Unit,
    onClickDelete: () -> Unit
) {
    Box(modifier = modifier.background(fermaColors.card)) {
        HorizontalDivider(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(1f),
            thickness = 1.dp,
            color = fermaColors.pick(gray_6, fermaColors.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BorderButton(
                iconRes = R.drawable.baseline_delete_24,
                iconColor = fermaColors.error,
                text = stringResource(R.string.button_delete),
                textColor = fermaColors.error,
                enabled = enabled,
                onClick = onClickDelete,
                modifier = Modifier.weight(1f)
            )
            GradientButton(
                text = stringResource(R.string.button_edit_2),
                prefixIconRes = R.drawable.icon_edit,
                onClick = onClickUpdate,
                enabled = true,
                modifier = Modifier.weight(1f),
                colors = colors
            )
        }
    }
}

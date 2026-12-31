package com.zaroslikov.desing.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zaroslikov.desing.R
import com.zaroslikov.desing.theme.dark
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.white

@Composable
fun AlertDialogInfo(
    onConfirmation: () -> Unit,
    @StringRes intTitleText: Int,
    @StringRes intText: Int,
) {
    AlertDialog(
        icon = {
            Icon(painterResource(R.drawable.icon_info), contentDescription = "Example Icon")
        },
        title = {
            Text(text = stringResource(intTitleText))
        },
        text = {
            Text(text = stringResource(intText), textAlign = TextAlign.Justify)
        },
        onDismissRequest = onConfirmation,
        confirmButton = {
            TextButton(
                onClick = onConfirmation
            ) {
                Text(stringResource(R.string.button_text_great))
            }
        }
    )
}

@Composable
fun AlertDialogBase(
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(16.dp),
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = { onDismissRequest() }) {
        Card(
            modifier = modifier
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = fermaColors.card),
        ) {
            Column(
                modifier = Modifier.padding(paddingValues)
            ) {
                content()
            }
        }
    }
}

@Composable
fun AlertDialogStandard(
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(16.dp),
    @StringRes titleRes: Int,
    @DrawableRes iconRes: Int,
    titleBackgroundColor: Color,
    onDismissRequest: () -> Unit,
    onClick: () -> Unit,
    colors: List<Color>,
    isShowCancelButton: Boolean = true,
    enabled: Boolean = true,
    isScroll: Boolean = true,
    @StringRes textButtonRes: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialogBase(
        modifier = modifier,
        paddingValues = PaddingValues(),
        onDismissRequest = onDismissRequest
    ) {
        Column {
            Column(
                modifier = Modifier.background(color = titleBackgroundColor),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(paddingValues),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconGradient(
                            sizeCard = 48.dp,
                            icon = iconRes,
                            colorIcon = white,
                            colors = colors
                        )
                        Text(
                            stringResource(titleRes),
                            style = text_16,
                            color = fermaColors.text
                        )
                    }
                    IconButton(
                        onClick = onDismissRequest
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.baseline_clear_24),
                            contentDescription = null, tint = fermaColors.foreground(marengo)
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = fermaColors.border)
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 16.dp)
                    .then(
                        if (isScroll)
                            Modifier.verticalScroll(rememberScrollState())
                        else Modifier
                    )
            ) {
                content()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth().height(IntrinsicSize.Min)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isShowCancelButton)
                    GradientButton(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        colors = listOf(fermaColors.control, fermaColors.control),
                        text = stringResource(R.string.button_text_cancel_2),
                        textColor = fermaColors.foreground(dark),
                        onClick = onDismissRequest
                    )
                GradientButton(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    colors = colors,
                    enabled = enabled,
                    isShadow = true,
                    text = stringResource(textButtonRes),
                    onClick = onClick
                )
            }
        }
    }
}

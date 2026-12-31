package com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.main

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.R as DesingR
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.black_1
import com.zaroslikov.desing.theme.blue_1
import com.zaroslikov.desing.theme.blue_13
import com.zaroslikov.desing.theme.blue_14
import com.zaroslikov.desing.theme.blue_20
import com.zaroslikov.desing.theme.blue_3
import com.zaroslikov.desing.theme.blue_9
import com.zaroslikov.desing.theme.green_11
import com.zaroslikov.desing.theme.green_8
import com.zaroslikov.desing.theme.green_9
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_4
import com.zaroslikov.desing.theme.orang_5
import com.zaroslikov.desing.theme.price_green
import com.zaroslikov.desing.theme.price_green_2
import com.zaroslikov.desing.theme.red_14
import com.zaroslikov.fermacompose2.supportFun.toConvertZero
import com.zaroslikov.desing.components.BaseBottomSheet
import com.zaroslikov.desing.components.BigButton
import com.zaroslikov.desing.components.BigColorCard
import com.zaroslikov.desing.components.BorderCard
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.IconTransaction2
import com.zaroslikov.desing.components.InfoCard
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedNumberNew
import com.zaroslikov.desing.theme.text_14
import com.zaroslikov.desing.theme.text_16
import com.zaroslikov.desing.theme.text_20
import com.zaroslikov.desing.theme.text_24
import com.zaroslikov.desing.components.CircleShape
import com.zaroslikov.desing.theme.violet_13
import com.zaroslikov.desing.theme.violet_14
import com.zaroslikov.desing.theme.violet_3
import com.zaroslikov.desing.theme.white

@Composable
fun OvoscopBottomSheet(
    /* currentDay: Int,*/
    isLantern: Boolean,
    ovoscopyState: OvoskopyState,
    onIntent: (BookmarkIntent) -> Unit
) {
    val hintList = listOf(
        R.string.bookmark_screen_hint_remember_1,
        R.string.bookmark_screen_hint_remember_2,
        R.string.bookmark_screen_hint_remember_3,
        R.string.bookmark_screen_hint_remember_4
    )
    val hintListTwo = listOf(
        R.string.bookmark_screen_hint_ovoscopy_1,
        R.string.bookmark_screen_hint_ovoscopy_2,
        R.string.bookmark_screen_hint_ovoscopy_3,
        R.string.bookmark_screen_hint_ovoscopy_4,
        R.string.bookmark_screen_hint_ovoscopy_5,
        R.string.bookmark_screen_hint_ovoscopy_6
    )
    BaseBottomSheet(
        isScroll = true,
        title = "Овоскопировние",
        onDismissRequest = {
            onIntent(BookmarkIntent.OpenOvoscopBottomSheetClick(false))
        },
        contentBottom = {
            BottomPanel(
                isLantern = isLantern,
                onLanternClick = { onIntent(BookmarkIntent.LanternClick) },
                onCompleteClick = { onIntent(BookmarkIntent.CompleteOvoscopClick(true)) }
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            BigColorCard(
                colors = listOf(violet_13, violet_14),
                padding = PaddingValues(20.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTransaction2(
                            sizeCard = 52.dp,
                            icon = R.drawable.ic_ovos2,
                            iconColor = white,
                            boxColor = white.copy(alpha = 0.2f)
                        )
                        Text(
                            ovoscopyState.titleText,
                            style = text_20,
                            color = white
                        )
                    }
                    Text(
                        ovoscopyState.titleSupText,
                        style = text_14,
                        color = white.copy(alpha = 0.8f)
                    )
                }
            }
            CardFieldNew(
                padding = PaddingValues()
            ) {
                Column(
                    modifier = Modifier.height(350.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = ovoscopyState.image),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    modifier = Modifier
                        .background(fermaColors.container(violet_3))
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        stringResource(R.string.bookmark_screen_ovoscopy_paint_support),
                        style = text_14,
                        color = fermaColors.text,
                        textAlign = TextAlign.Center
                    )
                }
            }
            FermaCard(
                title = stringResource(R.string.entry_bookmark_warning_title),
                description = stringResource(R.string.bookmark_screen_warning_text),
                variant = FermaCardVariant.Warning
            )
            InfoCard(
                colorBackground = fermaColors.container(blue_3),
                colorBorder = fermaColors.container(blue_9),
                colorIcon = fermaColors.foreground(blue_1),
                colorIconBackground = fermaColors.container(blue_13),
                colorTitle = fermaColors.foreground(blue_14),
                icon = R.drawable.outline_book_5_24,
                title = R.string.bookmark_screen_hint_ovoscopy_title
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hintListTwo.forEach {
                        LineWithMarker(fermaColors.foreground(blue_20), it)
                    }
                }
            }
            InfoCard(
                colorBackground = fermaColors.container(price_green_2),
                colorBorder = fermaColors.container(green_11),
                colorIcon = fermaColors.foreground(price_green),
                colorIconBackground = fermaColors.container(green_8),
                colorTitle = fermaColors.foreground(green_9),
                icon = R.drawable.outline_info_24,
                title = R.string.bookmark_screen_hint_remember_title,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hintList.forEach {
                        LineWithMarker(fermaColors.foreground(green_9), it)
                    }
                }
            }
        }
    }
}

@Composable
private fun LineWithMarker(
    markerColor: Color,
    @StringRes text: Int
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircleShape(color = markerColor, 6.dp)
        Text(stringResource(text), style = text_14, color = fermaColors.foreground(black_1))
    }
}


@Composable
private fun BottomPanel(
    isLantern: Boolean,
    onLanternClick: () -> Unit,
    onCompleteClick: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    Log.i("bookmark", "isLantern: $isLantern")

    val (backgroundColor, borderColor, text) = if (isLantern) Triple(
        listOf(fermaColors.container(orang_4), fermaColors.container(orang_4)),
        fermaColors.container(orang_5),
        R.string.bookmark_screen_off
    ) else Triple(
        listOf(fermaColors.card, fermaColors.card),
        fermaColors.border,
        R.string.bookmark_screen_lantern
    )
    toggleFlashlight(context, isLantern)

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            backgroundColors = backgroundColor,
            borderStroke = BorderStroke(1.dp, borderColor),
            text = text,
            icon = if (isLantern) R.drawable.outline_flashlight_off_24 else R.drawable.outline_flashlight_on_24,
            onClick = onLanternClick
        )
        BigButton(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            backgroundColors = listOf(violet_13, violet_14),
            text = R.string.button_сomplete,
            icon = DesingR.drawable.icon_check,
            textColor = white,
            onClick = { onCompleteClick(true) }
        )
    }
}

private fun toggleFlashlight(context: Context, enabled: Boolean) {
    val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
        cameraManager.getCameraCharacteristics(id)
            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }
    Log.i("bookmark", "toggleFlashlight cameraId: $cameraId $enabled ")
    cameraId?.let {
        cameraManager.setTorchMode(it, enabled)
    }
}

@Composable
fun OvoscopEndBottomSheet(
    currentEgg: Int,
    rejectedEgg: String,
    enabled: Boolean,
    onIntent: (BookmarkIntent) -> Unit
) {
    val suffix = stringResource(R.string.bookmark_screen_eggs)
    BaseBottomSheet(
        skipPartiallyExpanded = true,
        title = stringResource(R.string.bookmark_screen_ovoscopy_results),
        onDismissRequest = { onIntent(BookmarkIntent.CompleteOvoscopClick(false)) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            BorderCard(
                borderColor = fermaColors.container(green_11),
                containerColor = fermaColors.container(price_green_2),
                padding = PaddingValues(16.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.bookmark_screen_ovoscopy_was),
                            style = text_14,
                            color = fermaColors.foreground(marengo)
                        )
                        Text("$currentEgg $suffix", style = text_14, color = fermaColors.text)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.bookmark_screen_ovoscopy_rejected),
                            style = text_14,
                            color = fermaColors.error
                        )
                        Text(
                            "${rejectedEgg.toConvertZero()} $suffix",
                            style = text_14,
                            color = fermaColors.foreground(red_14)
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = fermaColors.border)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.bookmark_screen_ovoscopy_left),
                            style = text_16,
                            color = fermaColors.text
                        )
                        Text(
                            "${currentEgg - rejectedEgg.toConvertZero()} $suffix",
                            style = text_24,
                            color = fermaColors.foreground(green_9)
                        )
                    }
                }
            }
            OutlinedNumberNew(
                value = rejectedEgg,
                onValueChange = { onIntent(BookmarkIntent.RejectedEggChanged(it)) },
                intRes = R.string.bookmark_screen_rejected_egg,
                intResSup = R.string.entry_bookmark_support_count_egg,
                intResError = R.string.entry_bookmark_error_reject_count,
                isError = !enabled,
                drawableRes = R.drawable.outline_cancel_24
            )
            BottomPanel(
                enabled = enabled,
                onCancelClick = { onIntent(BookmarkIntent.CompleteOvoscopClick(false)) },
                onSaveClick = { onIntent(BookmarkIntent.SaveEggClick) }
            )
        }
    }
}

@Composable
private fun BottomPanel(
    enabled: Boolean,
    onCancelClick: () -> Unit,
    onSaveClick: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            borderStroke = BorderStroke(1.dp, fermaColors.border),
            text = DesingR.string.button_cancel,
            onClick = onCancelClick
        )
        BigButton(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            backgroundColors = listOf(
                Color(0xFF00A63E),
                Color(0xFF009966)
            ),
            text = DesingR.string.button_save,
            textColor = white,
            enabled = enabled,
            onClick = onSaveClick
        )
    }
}

package com.zaroslikov.desing.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_6

@Composable
fun BaseSlider(
    modifier: Modifier = Modifier,
    percentFloat: Float,
    color: Color
) {
    // У белой шкалы поверх градиента сохраняем полупрозрачную дорожку.
    val track = if (fermaColors.isDark && color != Color.White) fermaColors.border
    else gray_6.copy(alpha = 0.5f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(percentFloat)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color)
        )
    }
}

@Composable
fun SliderGradient(
    modifier: Modifier = Modifier,
    percentFloat: Float,
    colors: List<Color>
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(fermaColors.pick(gray_6, fermaColors.border))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(percentFloat)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .drawBehind {
                    val gradient = Brush.linearGradient(
                        colors = colors,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f)
                    )
                    drawRoundRect(
                        brush = gradient,
                        cornerRadius = CornerRadius(50.dp.toPx())
                    )
                })
    }
}

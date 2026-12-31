package com.zaroslikov.assistant.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.gray_6
import com.zaroslikov.desing.theme.green_2
import com.zaroslikov.desing.theme.green_6
import com.zaroslikov.desing.theme.purple
import com.zaroslikov.desing.theme.purple_light
import com.zaroslikov.desing.theme.red_7

internal val userBubbleColor: Color
    @Composable get() = fermaColors.pick(green_6, green_2)

internal val assistantBubbleColor: Color
    @Composable get() = fermaColors.pick(gray_6, fermaColors.card)

internal val assistantAccent: Color
    @Composable get() = fermaColors.foreground(purple)

internal val assistantAccentContainer: Color
    @Composable get() = fermaColors.container(purple_light)

internal val assistantMicActive = red_7

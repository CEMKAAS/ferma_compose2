package com.zaroslikov.desing.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Цвета интерфейса. Исходные цвета в Palette.kt остаются доступными для градиентов и экспорта. */
@Immutable
class FermaColors private constructor(val isDark: Boolean) {
    val background = pick(white, Color(0xFF171717))
    val card = pick(white, Color(0xFF252525))
    val control = pick(gray_6, Color(0xFF303030))
    val border = pick(grey_2, Color(0xFF3B3B3B))
    val text = pick(black_2, Color(0xFFF5F5F5))
    val secondaryText = pick(gray_7, Color(0xFFBDBDBD))
    val inactive = pick(grey, Color(0xFF939393))
    val accent = pick(green_shamrock, green_3)
    val onAccent = pick(white, background)
    val purple = pick(violet_1, Color(0xFFC7A4FF))
    val warning = pick(orang_2, Color(0xFFFFB766))
    val error = pick(error_base, Color(0xFFFF998F))

    fun pick(light: Color, dark: Color): Color = if (isDark) dark else light

    /** Цвет знака или подписи на нейтральной поверхности, с учётом раздела. */
    fun foreground(light: Color): Color {
        if (!isDark) return light
        return when (light) {
            black, black_1, black_2, black_3, Color.Black, blue_10, blue_12 -> text
            marengo, dark, gray_7, grey_3, blue_11, Color.DarkGray -> secondaryText
            grey, gray_8, Color.Gray, Color.LightGray -> inactive
            green_shamrock, green_2, green_5, green_6, green_7, green_9, green_13,
            green_14, price_green -> accent
            animal_1, animal_4, green_10, green_16, green_17 -> Color(0xFF61DFD0)
            animal_2, blue_15, blue_21, Color(0xFF0891B2) -> Color(0xFF70DDF4)
            blue_1, blue_4, blue_8, blue_14, blue_16, blue_17, blue_18, blue_19,
            blue_20 -> Color(0xFF91C4FF)
            blue_7, violet_1, violet_2, violet_4, violet_6, violet_7, violet_9,
            violet_12, violet_13, violet_15, violet_16, com.zaroslikov.desing.theme.purple -> purple
            orang_1, orang_2, orang_6, orang_7, orang_9, orang_10, orang_11, orang_15,
            orang_16, orang_17, orang_18, orang_21, orang_22, orang_23, Color(0xFFA64B00) -> warning
            error_base, red_1, red_4, red_6, red_7, red_10, red_13, red_14, Color.Red -> error
            red_5, red_17, red_18, Color(0xFFDB2777) -> Color(0xFFFFA4D0)
            else -> light
        }
    }

    /** Подложки значков, меток и уведомлений. Не применяется к фотографиям и заливкам разделов. */
    fun container(light: Color): Color {
        if (!isDark) return light
        return when (light) {
            white -> card
            ghostly_white, gray_6, gray_9 -> control
            grey_2, gray_4, gray_8, Color.LightGray -> border
            alabaster, green_1, green_4, green_8, green_11, green_12, price_green_2 -> Color(0xFF183D32)
            animal_3, green_15, green_g_3, green_g_4 -> Color(0xFF153C3C)
            blue_3, blue_5, blue_6, blue_9, blue_13 -> Color(0xFF20344E)
            violet_3, violet_5, violet_8, violet_10, violet_11 -> Color(0xFF38294D)
            orang_3, orang_4, orang_5, orang_8, orang_13, orang_14, orang_19, orang_20 -> Color(0xFF49321D)
            red_2, red_3, red_8, red_9, red_11, red_12, red_15 -> Color(0xFF492B2B)
            red_16 -> Color(0xFF45273A)
            else -> light
        }
    }

    companion object {
        val Light = FermaColors(isDark = false)
        val Dark = FermaColors(isDark = true)
    }
}

internal val LocalFermaColors = staticCompositionLocalOf { FermaColors.Light }

val fermaColors: FermaColors
    @Composable @ReadOnlyComposable get() = LocalFermaColors.current

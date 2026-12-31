package com.zaroslikov.desing.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FermaColorsTest {
    @Test
    fun lightKeepsOriginalSurfaceAndContentColors() {
        with(FermaColors.Light) {
            assertEquals(white, background)
            assertEquals(white, card)
            assertEquals(gray_6, control)
            assertEquals(grey_2, border)
            assertEquals(black_2, text)
            assertEquals(gray_7, secondaryText)
            assertEquals(green_shamrock, accent)
            for (color in listOf(blue_1, blue_3, animal_1, orang_2, violet_5, Color.Transparent)) {
                assertEquals(color, foreground(color))
                assertEquals(color, container(color))
            }
        }
    }

    @Test
    fun graphiteUsesTheApprovedRoles() {
        with(FermaColors.Dark) {
            assertEquals(Color(0xFF171717), background)
            assertEquals(Color(0xFF252525), card)
            assertEquals(Color(0xFF303030), control)
            assertEquals(Color(0xFF3B3B3B), border)
            assertEquals(Color(0xFFF5F5F5), text)
            assertEquals(Color(0xFFBDBDBD), secondaryText)
            assertEquals(Color(0xFF939393), inactive)
            assertEquals(Color(0xFF5EE9B5), accent)
            assertEquals(Color(0xFFC7A4FF), purple)
            assertEquals(Color(0xFFFFB766), warning)
            assertEquals(Color(0xFFFF998F), error)
            assertEquals(Color.Transparent, container(Color.Transparent))
            assertEquals(Color.Unspecified, foreground(Color.Unspecified))
        }
    }

    @Test
    fun graphiteTextIsLegibleOnSurfacesAndSemanticTints() {
        with(FermaColors.Dark) {
            fun assertContrast(ink: Color, fill: Color) {
                val ratio = (ink.luminance() + 0.05f) / (fill.luminance() + 0.05f)
                assertTrue("$ink / $fill = $ratio", ratio >= 4.5f)
            }
            for (surface in listOf(background, card, control)) {
                for (ink in listOf(text, secondaryText, accent, purple, warning, error)) {
                    assertContrast(ink, surface)
                }
            }
            assertContrast(accent, onAccent)
            for ((ink, fill) in listOf(
                blue_8 to blue_3, green_9 to green_8, red_14 to red_11,
                orang_6 to orang_4, violet_6 to violet_3, animal_4 to animal_3
            )) {
                assertContrast(foreground(ink), container(fill))
            }
        }
    }
}

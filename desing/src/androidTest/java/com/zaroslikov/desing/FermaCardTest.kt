package com.zaroslikov.desing

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.components.CardFieldNew
import com.zaroslikov.desing.components.feature.FermaAdaptiveRow
import com.zaroslikov.desing.components.feature.FermaCard
import com.zaroslikov.desing.components.feature.FermaCardVariant
import com.zaroslikov.desing.theme.FermaCompose2Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FermaCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cardsKeepBothColumnsAtNormalScaleAndStackAtDoubleScale() {
        val fontScale = mutableStateOf(1f)
        val widths = listOf(320, 360)
        compose.setContent {
            FermaCompose2Theme(darkTheme = true) {
                val density = Density(LocalDensity.current.density, fontScale.value)
                CompositionLocalProvider(LocalDensity provides density) {
                    Column {
                        widths.forEach { screen ->
                            // На каждую сторону приходится 16 dp снаружи и 20 dp внутри карточки.
                            Column(Modifier.width((screen - 72).dp)) {
                                FermaAdaptiveRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    equalHeight = true
                                ) {
                                    Spacer(Modifier.weight(1f).height(20.dp).testTag("left-$screen"))
                                    Spacer(Modifier.weight(1f).height(20.dp).testTag("right-$screen"))
                                }
                            }
                        }
                    }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        widths.forEach { screen ->
            val left = bounds("left-$screen")
            val right = bounds("right-$screen")
            assertEquals(left.top, right.top, 1f)
            assertTrue(right.left > left.right)
        }
        compose.runOnIdle { fontScale.value = 2f }
        widths.forEach { screen ->
            val top = bounds("left-$screen")
            val bottom = bounds("right-$screen")
            assertEquals(top.left, bottom.left, 1f)
            assertTrue(bottom.top > top.bottom)
            assertEquals(top.width, bottom.width, 1f)
        }
    }

    @Test
    fun defaultCardUsesTwentyDpInsetsAndKeepsSectionsSeparate() {
        compose.setContent {
            FermaCompose2Theme {
                FermaCard(Modifier.width(328.dp).testTag("card")) {
                    Spacer(Modifier.height(20.dp).width(40.dp).testTag("first"))
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
        compose.onNodeWithTag("first").assertLeftPositionInRootIsEqualTo(20.dp)
        // На дробной плотности каждый отступ и каждый дочерний блок округляются отдельно.
        val height = with(compose.density) { (4 * 20.dp.roundToPx() + 12.dp.roundToPx()).toDp() }
        compose.onNodeWithTag("card").assertHeightIsEqualTo(height)
    }

    @Test
    fun sampleCardsShowTheirOwnPaletteAndOnlyInteractiveCardsHandleClicks() {
        var clicks = 0
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) {
                FlowRow(
                    modifier = Modifier.testTag("samples").background(Color.White).padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(52.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val card = Modifier.width(328.dp)
                    FermaCard("Молоко", "Утренний надой · 12 л", card.testTag("base"))
                    FermaCard(
                        "Удой за неделю", "84 л · В среднем 12 л в день",
                        card.testTag("gradient"), FermaCardVariant.Gradient, onClick = { clicks++ }
                    )
                    FermaCard(
                        "Мало корма", "Сена хватит ещё на 2 дня",
                        card.testTag("warning"), FermaCardVariant.Warning
                    )
                }
            }
        }
        val base = compose.onNodeWithTag("base").assertHasNoClickAction().captureToImage().toPixelMap()
        val gradient = compose.onNodeWithTag("gradient").captureToImage().toPixelMap()
        val warning = compose.onNodeWithTag("warning").assertHasNoClickAction().captureToImage().toPixelMap()
        assertEquals(Color.White, base[base.width / 2, base.height / 2])
        assertEquals(Color(0xFFFFF2DF), warning[warning.width / 2, warning.height / 2])
        val start = gradient[gradient.width / 8, gradient.height / 8]
        val end = gradient[gradient.width * 7 / 8, gradient.height * 7 / 8]
        assertTrue(start.green > end.green && end.green > end.blue && end.blue > end.red)
        assertEquals(Color(0xFF19262A), layout("Молоко").layoutInput.style.color)
        assertEquals(Color(0xFF5D696E), layout("Утренний надой · 12 л").layoutInput.style.color)
        assertEquals(Color.White, layout("Удой за неделю").layoutInput.style.color)
        assertEquals(Color.White, layout("84 л · В среднем 12 л в день").layoutInput.style.color)
        assertEquals(Color(0xFFA5530B), layout("Мало корма").layoutInput.style.color)
        assertEquals(Color(0xFFA5530B), layout("Сена хватит ещё на 2 дня").layoutInput.style.color)
        capture("samples")
        compose.onNodeWithText("Удой за неделю").performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun graphiteChangesNeutralAndWarningCardsButKeepsTheGradientAndWhiteText() {
        val dark = mutableStateOf(false)
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark.value) {
                Column {
                    FermaCard("Объём", "12 л", Modifier.testTag("base"))
                    FermaCard("Удой", "84 л", Modifier.testTag("gradient"), FermaCardVariant.Gradient)
                    FermaCard(null, "Мало корма", variant = FermaCardVariant.Warning)
                }
            }
        }
        fun sample(tag: String): Color {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return pixels[pixels.width * 3 / 4, pixels.height / 2]
        }
        val gradient = sample("gradient")
        compose.runOnIdle { dark.value = true }
        assertEquals(Color(0xFF252525), sample("base"))
        assertEquals(Color(0xFFF5F5F5), layout("Объём").layoutInput.style.color)
        assertEquals(Color(0xFFBDBDBD), layout("12 л").layoutInput.style.color)
        assertEquals(Color(0xFFFFB766), layout("Мало корма").layoutInput.style.color)
        assertEquals(gradient, sample("gradient"))
        assertEquals(Color.White, layout("Удой").layoutInput.style.color)
        assertEquals(Color.White, layout("84 л").layoutInput.style.color)
    }

    @Test
    fun warningWithoutTitleWrapsLargeTextOnNarrowScreens() {
        val message = "Сена хватит ещё на 2 дня. Проверьте остатки на складе."
        compose.setContent {
            FermaCompose2Theme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                    FermaCard(null, message, Modifier.width(280.dp).testTag("narrow"), FermaCardVariant.Warning)
                }
            }
        }
        val result = layout(message)
        assertTrue(result.lineCount > 1)
        assertFalse(result.hasVisualOverflow)
        capture("narrow")
    }

    @Test
    fun recordStripeDoesNotTurnIntoAFullBackgroundWhenClickIsAbsent() {
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) {
                Column {
                    val colors = listOf(Color.Red, Color.Blue)
                    CardFieldNew(Modifier.testTag("static"), colors = colors) { Text("Запись") }
                    CardFieldNew(Modifier.testTag("active"), colors = colors, onClick = {}) { Text("Проект") }
                }
            }
        }
        for (tag in listOf("static", "active")) {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            val stripe = pixels[with(compose.density) { 3.dp.roundToPx() }, pixels.height / 2]
            assertTrue(stripe.red > 0.3f && stripe.blue > 0.3f && stripe.green < 0.1f)
            assertEquals(Color.White, pixels[pixels.width * 3 / 4, pixels.height / 2])
        }
    }

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun capture(tag: String) {
        if (InstrumentationRegistry.getArguments().getString("cardScreens") != "true") return
        val files = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val image = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        files.resolve("$tag.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}

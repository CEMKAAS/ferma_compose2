package com.zaroslikov.desing

import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.FermaCompose2Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FermaFieldPairTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun regularFormGivesMoreSpaceToTheDate() {
        showPair(328.dp)
        val date = compose.onNodeWithTag("date").getUnclippedBoundsInRoot()
        val time = compose.onNodeWithTag("time").getUnclippedBoundsInRoot()
        assertEquals(date.top.value, time.top.value, 1f)
        assertEquals(12f, (time.left - date.right).value, 1f)
        assertEquals(328f, (time.right - date.left).value, 1f)
        assertTrue(date.right - date.left > time.right - time.left)
        assertEquals(date.bottom.value, time.bottom.value, 1f)
    }

    @Test
    fun narrowScreenKeepsTheWholeDateOnOneLine() {
        showPair(304.dp)
        assertStacked(304.dp)
        val date = compose.onNodeWithTag("date").getUnclippedBoundsInRoot()
        assertEquals(58f, (date.bottom - date.top).value, 1f)
    }

    @Test
    fun narrowCardStacksBothFieldsAtFullWidth() {
        showPair(264.dp)
        assertStacked(264.dp)
    }

    @Test
    fun largeTextStacksFieldsEvenInARegularForm() {
        showPair(328.dp, fontScale = 1.5f)
        assertStacked(328.dp)
    }

    private fun assertStacked(width: Dp) {
        val date = compose.onNodeWithTag("date").getUnclippedBoundsInRoot()
        val time = compose.onNodeWithTag("time").getUnclippedBoundsInRoot()
        assertEquals(10f, (time.top - date.bottom).value, 1f)
        assertEquals(date.left.value, time.left.value, 1f)
        assertEquals(width.value, (date.right - date.left).value, 1f)
        assertEquals(width.value, (time.right - time.left).value, 1f)
    }

    private fun showPair(width: Dp, fontScale: Float = 1f) {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                FermaCompose2Theme {
                    FermaFieldPair(
                        firstWeight = 1.7f,
                        modifier = Modifier.requiredWidth(width),
                        first = { modifier ->
                            FermaTextField(
                                value = "19 декабря 2026", onValueChange = {}, label = "Дата",
                                modifier = modifier.testTag("date"), readOnly = true, fieldIcon = FermaFieldIcon.Date
                            )
                        },
                        second = { modifier ->
                            FermaTextField(
                                value = "08:30", onValueChange = {}, label = "Время",
                                modifier = modifier.testTag("time"), readOnly = true, fieldIcon = FermaFieldIcon.Time
                            )
                        }
                    )
                }
            }
        }
    }
}

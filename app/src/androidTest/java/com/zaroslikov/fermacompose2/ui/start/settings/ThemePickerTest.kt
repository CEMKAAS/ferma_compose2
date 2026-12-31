package com.zaroslikov.fermacompose2.ui.start.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.fermacompose2.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ThemePickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allChoicesApplyImmediatelyAndShowTheCurrentSelection() {
        var current by mutableStateOf(ThemeMode.SYSTEM)
        val changes = mutableListOf<ThemeMode>()
        compose.setContent {
            FermaCompose2Theme(darkTheme = current.isDark(systemDark = false)) {
                val density = Density(LocalDensity.current.density, fontScale = 2f)
                CompositionLocalProvider(LocalDensity provides density) {
                    Column(Modifier.width(288.dp)) {
                        AppearanceCard(current) {
                            current = it
                            changes.add(it)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Внешний вид").assertIsDisplayed()
        var selectedLabel = "Как в системе"
        for (next in listOf("Тёмная", "Светлая", "Как в системе")) {
            compose.onNodeWithText(selectedLabel).assertIsDisplayed().performClick()
            compose.onNode(hasText(selectedLabel) and isSelected()).assertIsSelected()
            compose.onNodeWithText(next).assertIsDisplayed().performClick()
            compose.onNodeWithText(next).assertIsDisplayed()
            selectedLabel = next
        }
        compose.runOnIdle {
            assertEquals(listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM), changes)
        }
    }
}

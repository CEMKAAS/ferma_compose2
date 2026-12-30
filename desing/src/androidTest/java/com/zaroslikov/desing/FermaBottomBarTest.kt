package com.zaroslikov.desing

import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaBottomBar
import com.zaroslikov.desing.components.feature.FermaBottomBarItem
import com.zaroslikov.desing.theme.FermaCompose2Theme
import org.junit.Rule
import org.junit.Test

class FermaBottomBarTest {
    @get:Rule val compose = createComposeRule()

    private val labels = listOf("Журнал", "Склад", "Финансы")
    private val icons = listOf(R.drawable.icon_list, R.drawable.icon_group, R.drawable.icon_setting)

    @Test
    fun equalTabsShowOnlyIconsAndExposeAccessibleLabels() {
        showBar(360.dp)
        labels.forEach { label ->
            compose.onNodeWithContentDescription(label)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertHasClickAction()
                .assertWidthIsEqualTo(120.dp)
                .assertHeightIsEqualTo(48.dp)
            compose.onNodeWithContentDescription(label, useUnmergedTree = true)
                .assertWidthIsEqualTo(24.dp)
                .assertHeightIsEqualTo(24.dp)
            compose.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun tappingEachTabOnNarrowScreenMovesSelection() {
        showBar(300.dp)
        compose.onNodeWithContentDescription("Склад").assertIsSelected()
        labels.forEach { selected ->
            compose.onNodeWithContentDescription(selected).performClick()
            labels.forEach { label ->
                val tab = compose.onNodeWithContentDescription(label)
                if (label == selected) tab.assertIsSelected() else tab.assertIsNotSelected()
            }
        }
    }

    private fun showBar(width: Dp) {
        compose.setContent {
            FermaCompose2Theme {
                var selected by remember { mutableIntStateOf(1) }
                FermaBottomBar(modifier = Modifier.requiredWidth(width)) {
                    labels.forEachIndexed { index, label ->
                        FermaBottomBarItem(
                            selected = selected == index,
                            iconRes = icons[index],
                            label = label,
                            onClick = { selected = index }
                        )
                    }
                }
            }
        }
    }
}

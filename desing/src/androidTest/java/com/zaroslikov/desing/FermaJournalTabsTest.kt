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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaJournalTab
import com.zaroslikov.desing.components.feature.FermaJournalTabs
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.violet_13
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FermaJournalTabsTest {
    @get:Rule val compose = createComposeRule()

    private val tabs = listOf(
        "Списания", "Переработка", "Продажи", "Продукция", "Покупки", "Корм", "Животные"
    ).map { FermaJournalTab(R.drawable.icon_list, it, violet_13) }

    @Test
    fun allSevenIconsShareOneRowAndExposeTheirLabelsToAccessibility() {
        showTabs(360.dp)
        val first = compose.onNodeWithContentDescription(tabs.first().label).fetchSemanticsNode().boundsInRoot
        val step = with(compose.density) { 48.dp.toPx() }
        tabs.forEachIndexed { index, tab ->
            val bounds = compose.onNodeWithContentDescription(tab.label)
                .assertIsDisplayed()
                .assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .fetchSemanticsNode().boundsInRoot
            assertEquals(first.center.y, bounds.center.y, 1f)
            assertEquals(first.center.x + index * step, bounds.center.x, 2f)
            compose.onNodeWithText(tab.label, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun narrowRowShowsEveryTabAndMovesSelectionWithoutScrolling() {
        showTabs(320.dp)
        compose.onNodeWithContentDescription("Переработка").assertIsSelected()
        tabs.forEach { target ->
            compose.onNodeWithContentDescription(target.label).assertIsDisplayed().performClick()
            tabs.forEach { tab ->
                val node = compose.onNodeWithContentDescription(tab.label)
                if (tab == target) node.assertIsSelected() else node.assertIsNotSelected()
            }
        }
    }

    private fun showTabs(width: Dp) {
        compose.setContent {
            FermaCompose2Theme {
                var selected by remember { mutableIntStateOf(1) }
                FermaJournalTabs(
                    tabs = tabs,
                    selectedIndex = selected,
                    onTabSelected = { selected = it },
                    modifier = Modifier.requiredWidth(width)
                )
            }
        }
    }
}

package com.zaroslikov.desing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaJournalHeader
import com.zaroslikov.desing.theme.FermaCompose2Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FermaJournalHeaderTest {
    @get:Rule val compose = createComposeRule()

    private var query by mutableStateOf("")
    private var actions = 0

    @Test
    fun searchFocusesOnDemandAndCloseClearsQueryAndRestoresHeading() {
        showHeader()
        compose.onNodeWithText("Переработка")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        for (label in listOf("Поиск", "Фильтр")) {
            compose.onNodeWithContentDescription(label)
                .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        }
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.onNodeWithText("Переработка").assertDoesNotExist()
        compose.onNodeWithContentDescription("Поиск по сырью").assertIsFocused().performTextInput("Молоко")
        compose.onNodeWithContentDescription("Фильтр").performClick()
        compose.runOnIdle {
            assertEquals("Молоко", query)
            assertEquals(1, actions)
        }
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
        compose.runOnIdle { assertEquals("", query) }
    }

    @Test
    fun openingSearchKeepsCurrentPageAndDoesNotBlockLaterSwipes() {
        val titles = listOf("Продажи", "Продукция", "Покупки")
        lateinit var pager: PagerState
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FermaCompose2Theme {
                pager = rememberPagerState(initialPage = 1) { titles.size }
                HorizontalPager(state = pager) { page ->
                    var input by remember { mutableStateOf("") }
                    Box(Modifier.fillMaxSize()) {
                        FermaJournalHeader(
                            title = titles[page],
                            query = input,
                            onQueryChange = { input = it },
                            searchPlaceholder = "Поиск · ${titles[page]}",
                            actionDescription = "Фильтр",
                            onActionClick = {}
                        ) { Text("✓") }
                    }
                }
            }
        }
        fun assertPageUnmoved() = compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, 0.001f)
        }
        compose.onNodeWithText("Продукция").assertIsDisplayed()
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.mainClock.advanceTimeBy(112)
        assertPageUnmoved()
        compose.mainClock.autoAdvance = true
        val field = compose.onNodeWithContentDescription("Поиск · Продукция")
        field.assertIsDisplayed().assertIsFocused().performTextInput("Молоко")
        compose.onNodeWithText("Молоко").assertIsDisplayed()
        assertPageUnmoved()
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        compose.onNodeWithText("Продукция").assertIsDisplayed()
        assertPageUnmoved()
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText("Покупки").assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, pager.settledPage) }
    }

    @Test
    fun searchRevealsFromTheRightWithoutMovingFilter() {
        compose.mainClock.autoAdvance = false
        showHeader()
        val filter = compose.onNodeWithContentDescription("Фильтр")
        val initialFilter = filter.getBoundsInRoot()
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.mainClock.advanceTimeBy(112)
        val field = compose.onNode(hasSetTextAction())
        val mid = field.getBoundsInRoot()
        assertEquals(initialFilter, filter.getBoundsInRoot())
        compose.mainClock.advanceTimeBy(320)
        val end = field.getBoundsInRoot()
        assertTrue(mid.left > end.left && mid.left < mid.right)
        assertEquals(end.right, mid.right)
        assertEquals(initialFilter, filter.getBoundsInRoot())
    }

    @Test
    fun searchSurfaceMatchesButtonHeightBeforeAndAfterTyping() {
        showHeader()
        compose.onNodeWithContentDescription("Поиск").performClick()
        val field = compose.onNode(hasSetTextAction())
        val button = compose.onNodeWithContentDescription("Фильтр")
        val expectedHeight = with(compose.density) { 40.dp.roundToPx() }
        fun checkSurfaces() {
            val buttonTop = button.getUnclippedBoundsInRoot().top
            for (node in listOf(button, field)) {
                node.assertHeightIsEqualTo(48.dp)
                assertEquals(buttonTop, node.getUnclippedBoundsInRoot().top)
                // По центральной вертикали измеряем заливку без скруглений и внешних полей.
                val pixels = node.captureToImage().toPixelMap()
                val rows = (0 until pixels.height).filter { pixels[pixels.width / 2, it] != Color.White }
                assertEquals(expectedHeight.toDouble(), (rows.last() - rows.first() + 1).toDouble(), 1.0)
                assertEquals(rows.first().toDouble(), (pixels.height - 1 - rows.last()).toDouble(), 1.0)
            }
        }
        checkSurfaces()
        field.performTextInput("Молоко")
        checkSurfaces()
    }

    @Test
    fun restoredQueryAppearsWithoutRequestingFocus() {
        query = "Творог"
        showHeader()
        compose.onNodeWithText("Творог").assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun actionsMoveTogetherBelowSingleLineTitleOnNarrowScreenWithDoubleFont() {
        showHeader(fontScale = 2f)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(1, layout.lineCount)
        // Ширина абзаца в семантике может включать свободное место справа от текста.
        // Проверяем границы самой строки и видимость последнего символа.
        assertFalse(layout.isLineEllipsized(0))
        assertEquals("Переработка".length, layout.getLineEnd(0, visibleEnd = true))
        assertTrue(layout.getLineLeft(0) >= 0f)
        assertTrue(layout.getLineRight(0) <= layout.size.width)
        assertTrue(layout.getLineBottom(0) <= layout.size.height)
        val title = compose.onNodeWithText("Переработка").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithContentDescription("Поиск").assertIsDisplayed().getUnclippedBoundsInRoot()
        val filter = compose.onNodeWithContentDescription("Фильтр").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(search.top >= title.bottom)
        assertEquals(search.top, filter.top)
        assertTrue(search.right <= filter.left)
    }

    private fun showHeader(fontScale: Float = 1f) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FermaCompose2Theme {
                    FermaJournalHeader(
                        title = "Переработка",
                        query = query,
                        onQueryChange = { query = it },
                        searchPlaceholder = "Поиск по сырью",
                        actionDescription = "Фильтр",
                        onActionClick = { actions++ },
                        modifier = Modifier.width(320.dp).background(Color.White)
                    ) { Text("✓") }
                }
            }
        }
    }
}

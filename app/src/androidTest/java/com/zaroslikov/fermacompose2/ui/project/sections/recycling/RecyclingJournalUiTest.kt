package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.JournalSectionTabs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class RecyclingJournalUiTest {
    @get:Rule val compose = createComposeRule()

    private val milk = DomainWriteOffTable(
        title = "Молоко", count = 8.0, countSuffix = Suffix.LITERS, productOrigin = ProductOrigin.ADD,
        day = 25, month = 12, year = 2024, status = true, note = "", idPT = 1
    )
    private fun batch(id: Long, vararg titles: String, done: Boolean = false) = RecyclingItem(
        DomainRecycling(id = id, day = 25, month = 12, year = 2024, idPT = 1),
        titles.mapIndexed { index, title ->
            RecyclingProductItem(
                DomainRecyclingProduct(
                    id = id * 10 + index, recyclingId = id, title = title, count = 1.2,
                    countSuffix = Suffix.KILOGRAM, idPT = 1, useRelativeTime = titles.size == 1,
                    isCompleted = done, readyDay = 27, readyMonth = 12, readyYear = 2024, readyHour = 10
                ), if (done) null else 155L, if (done) 1f else if (titles.size == 1) .7f else .5f
            )
        }, listOf(milk)
    )

    private val active = listOf(
        batch(28, "Творог"),
        batch(29, "Сыр", "Сыворотка").copy(ingredients = listOf(milk.copy(count = 10.0))),
        batch(30, "Йогурт с ягодами").let { batch ->
            batch.copy(
                products = batch.products.map { it.copy(product = it.product.copy(count = 6.0, countSuffix = Suffix.LITERS)) },
                ingredients = listOf(milk.copy(count = 5.0), milk.copy(title = "Сливки", count = .5)) +
                    listOf("Сахар", "Малина", "Закваска").map { milk.copy(title = it, count = 100.0, countSuffix = Suffix.GRAM) }
            )
        },
        batch(33, "Сыр", "Сыворотка").copy(ingredients = listOf(milk.copy(title = "Цельное козье молоко", count = 10.0),
            milk.copy(title = "Соль"), milk.copy(title = "Закваска")))
    )
    private val completed = batch(31, "Масло", done = true)

    private fun threeProducts(done: Boolean) = batch(34, "Сыр", "Сыворотка", "Творог", done = done).let { item ->
        val (cheese, whey, curd) = item.products
        item.copy(products = listOf(
            cheese,
            whey.copy(product = whey.product.copy(count = 4.5, countSuffix = Suffix.LITERS)),
            curd.copy(product = curd.product.copy(count = 300.0, countSuffix = Suffix.GRAM))
        ))
    }

    private fun content(block: @Composable () -> Unit) {
        compose.setContent { FermaCompose2Theme { Box(Modifier.safeDrawingPadding()) { block() } } }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("recyclingScreens") != "true") return
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "screens")
        directory.mkdirs()
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun checkProductRows() {
        val rows = listOf("Сыр" to "1,2 кг", "Сыворотка" to "4,5 л", "Творог" to "300 г")
        val card = rows.fold(hasClickAction()) { matcher, (title, quantity) ->
            matcher and hasText(title) and hasText(quantity)
        }
        compose.onNode(card).assertIsDisplayed()
        fun bounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        rows.zipWithNext().forEach { (row, next) ->
            val bottom = maxOf(bounds(row.first).bottom, bounds(row.second).bottom)
            assertTrue("Нет отступа между ${row.first} и ${next.first}", bottom < bounds(next.first).top)
        }
        compose.onNode(card).performClick()
    }

    @Test fun journalShowsSevenSectionsAndOnlyTheCurrentTitle() {
        var target: Page? = null
        content {
            Column {
                JournalSectionTabs(Page.RECYCLING.ordinal) { target = Page.entries[it] }
                RecyclingJournal(active, false, {}, {}, {})
            }
        }
        val labels = listOf("Списания", "Переработка", "Продажи", "Продукция", "Покупки", "Корм", "Животные")
        val icons = labels.map { label ->
            val tab = compose.onNodeWithContentDescription(label).assertIsDisplayed()
            if (label == "Переработка") {
                tab.assertIsSelected()
                compose.onNodeWithText(label).assertIsDisplayed()
            } else {
                tab.assertIsNotSelected()
                compose.onNodeWithText(label).assertDoesNotExist()
            }
            tab.getUnclippedBoundsInRoot()
        }
        icons.zipWithNext().forEach { (left, right) ->
            assertEquals(left.top, right.top)
            assertTrue(left.right <= right.left)
        }
        compose.onNodeWithText("Творог").assertIsDisplayed()
        capture("journal-tabs")
        compose.onNodeWithContentDescription("Продажи").performClick()
        compose.runOnIdle { assertEquals(Page.SALE, target) }
    }

    @Test fun themeChangeKeepsSearchAndUpdatesJournalColors() {
        val dark = mutableStateOf(false)
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark.value) {
                Column(Modifier.background(fermaColors.background).safeDrawingPadding()) {
                    JournalSectionTabs(Page.RECYCLING.ordinal) {}
                    RecyclingJournal(active, false, {}, {}, {})
                }
            }
        }
        fun titleColor(): Color {
            val layout = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("Творог", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            return layout.single().layoutInput.style.color
        }
        assertEquals(Color(0xFF101828), titleColor())
        capture("theme-journal-light")
        compose.runOnIdle { dark.value = true }
        assertEquals(Color(0xFFF5F5F5), titleColor())
        capture("theme-journal-dark")
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("малин")
        compose.onNodeWithText("Найдена одна партия").assertIsDisplayed()
        compose.runOnIdle { dark.value = false }
        compose.onNode(hasSetTextAction()).assertTextContains("малин")
        compose.onNodeWithText("Найдена одна партия").assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
    }

    @Test fun productionRecyclingShowsAllQuantitiesAtDoubleFontOnNarrowScreen() {
        val dark = mutableStateOf(false)
        val batch = batch(28, "234").copy(ingredients = listOf(
            milk.copy(title = "2", count = 6.0, countSuffix = Suffix.PIECES),
            milk.copy(title = "Rrr", count = 6.0, countSuffix = Suffix.KILOGRAM)
        ))
        val output = batch.products.single()
        val item = batch.copy(products = listOf(output.copy(
            product = output.product.copy(count = 0.0), minutesLeft = 30L
        )))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                FermaCompose2Theme(darkTheme = dark.value) {
                    Box(Modifier.safeDrawingPadding().width(320.dp)
                        .background(fermaColors.background).padding(16.dp)) {
                        RecyclingInProgressBlock(listOf(item)) { _, _ -> }
                    }
                }
            }
        }
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            val bounds = listOf("2", "6 шт.", "Rrr", "6 кг.", "меньше часа").associateWith { text ->
                val layouts = mutableListOf<TextLayoutResult>()
                val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertEquals(text, 1, layout.lineCount)
                assertEquals(text, text.length, layout.getLineEnd(0, visibleEnd = true))
                // В семантике ширина абзаца может превышать ширину самого Text.
                // Проверяем видимые символы, а не свободное место в конце абзаца.
                val width = layout.size.width.toFloat()
                assertTrue(text, !layout.isLineEllipsized(0) && !layout.didOverflowHeight)
                assertTrue(text, layout.getLineLeft(0) >= 0f && layout.getLineRight(0) <= width)
                text.indices.forEach { index ->
                    val glyph = layout.getBoundingBox(index)
                    assertTrue(
                        "«$text», символ «${text[index]}», границы $glyph, ширина $width",
                        glyph.width > 0f && glyph.left >= 0f && glyph.right <= width
                    )
                }
                node.getUnclippedBoundsInRoot()
            }
            assertTrue(bounds.getValue("6 кг.").bottom <= bounds.getValue("меньше часа").top)
            capture(if (night) "production-narrow-dark" else "production-narrow-light")
        }
    }

    @Test fun journalSeparatesProductsAndOpensOneBatch() {
        var selected = 0L
        content { RecyclingJournal(listOf(threeProducts(false)), false, { selected = it }, {}, {}) }
        capture("journal-products")
        checkProductRows()
        compose.runOnIdle { assertEquals(34L, selected) }
    }

    @Test fun historySeparatesProductsAndOpensOneBatch() {
        var selected = 0L
        content { RecyclingHistory(listOf(threeProducts(true)), { selected = it }, {}) }
        capture("history-products")
        checkProductRows()
        compose.runOnIdle { assertEquals(34L, selected) }
    }

    private fun showLongJournal(): SemanticsNodeInteraction {
        val items = List(40) { batch(it + 1L, "Творог №${it + 1}") }
        content { RecyclingJournal(items, false, {}, {}, {}) }
        return compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
    }

    @Test fun scrollingTowardStartShowsPassiveSearchOnlyWhileAwayFromTop() {
        val list = showLongJournal()
        val field = compose.onNode(hasSetTextAction())
        field.assertDoesNotExist()
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -300f) }
        field.assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithContentDescription("Закрыть поиск").assertDoesNotExist()
        compose.onNodeWithContentDescription("Фильтр").assertIsDisplayed()
        capture("journal-scroll-search")
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 300f) }
        field.assertDoesNotExist()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
        list.performScrollToIndex(1)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -10000f) }
        compose.onNodeWithText("Творог №1").assertIsDisplayed()
        field.assertDoesNotExist()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
    }

    @Test fun tappingPassiveSearchAllowsEditingAndClosing() {
        val list = showLongJournal()
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -300f) }
        compose.onNode(hasSetTextAction()).performClick().assertIsFocused().performTextInput("№37")
        compose.onNodeWithText("Творог №37").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
    }

    @Test fun journalSearchIncludesHiddenIngredientsAndOpensTheMatchedBatch() {
        var selected = 0L
        content { RecyclingJournal(active + completed, false, { selected = it }, {}, {}) }
        compose.onNodeWithText("Творог").assertIsDisplayed()
        compose.onNodeWithText("Масло").assertDoesNotExist()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        capture("journal")
        compose.onNodeWithContentDescription("Поиск").performClick()
        capture("journal-open-search")
        compose.onNode(hasSetTextAction()).performTextInput("малин")
        compose.onNodeWithText("Найдена одна партия").assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        capture("journal-search")
        compose.onNodeWithText("Йогурт с ягодами").performClick()
        compose.runOnIdle { assertEquals(30L, selected) }
        compose.onNodeWithText("Сбросить поиск").performClick()
        compose.onNodeWithText("Творог").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        compose.onNodeWithText("Переработка").assertIsDisplayed()
    }

    @Test fun filtersUseMatchingCountsAndExposeHistory() {
        var history = false
        content { RecyclingJournal(active + completed, false, {}, {}, { history = true }) }
        compose.onNodeWithContentDescription("Фильтр").performClick()
        compose.onNodeWithText("Показать 4 партии").assertIsDisplayed()
        compose.onNodeWithText("Завершённые").reveal().assertIsDisplayed().performClick()
        compose.onNodeWithText("Показать 1 партию").performClick()
        compose.onNodeWithText("Масло").assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        compose.onNodeWithContentDescription("Фильтр").performClick()
        compose.onNodeWithText("История переработки").reveal().assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(history) }
    }

    @Test fun historySeparatesInterruptedBatchesAndUsesActualDate() {
        val interrupted = active.first().let { item ->
            item.copy(recycling = item.recycling.copy(interruptedAt = "2024-12-25T10:00",
                interruption = com.zaroslikov.domain.models.table.RecyclingInterruption(
                    item.products.map { it.product }, item.ingredients)))
        }
        var selected = 0L
        content { RecyclingHistory(listOf(interrupted, completed), { selected = it }, {}) }
        compose.onNodeWithText("Масло").assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        capture("journal-history")
        compose.onNodeWithText("Прерванные").performClick()
        compose.onNodeWithText("Среда, 25 декабря", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Творог").performClick()
        compose.runOnIdle { assertEquals(28L, selected) }
        compose.onNodeWithText("Масло").assertDoesNotExist()
    }

    @Test fun emptyJournalOpensCreation() {
        var created = false
        content { RecyclingJournal(emptyList(), false, {}, { created = true }, {}) }
        compose.onNodeWithText("Переработка").assertIsDisplayed()
        compose.onNodeWithText("Пока нет партий").assertIsDisplayed()
        capture("journal-empty")
        compose.onNodeWithText("Добавить переработку").performClick()
        compose.runOnIdle { assertTrue(created) }
    }

    @Test fun archivedJournalHidesCreationAndPreservesDetails() {
        var selected = 0L
        content { RecyclingJournal(active, true, { selected = it }, {}, {}) }
        compose.onNodeWithContentDescription("Добавить переработку").assertDoesNotExist()
        compose.onNodeWithText("Творог").performClick()
        compose.runOnIdle { assertEquals(28L, selected) }
    }
}

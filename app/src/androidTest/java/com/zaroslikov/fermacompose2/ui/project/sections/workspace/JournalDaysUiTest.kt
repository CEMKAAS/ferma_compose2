package com.zaroslikov.fermacompose2.ui.project.sections.workspace

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.TopAppBarNavigationNew
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddContainer2
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.mapperToBrieflyItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingJournal
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingProductItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class JournalDaysUiTest {
    @get:Rule val compose = createComposeRule()

    private fun batch(id: Long, date: LocalDate, title: String) = RecyclingItem(
        DomainRecycling(id, date.dayOfMonth, date.monthValue, date.year, idPT = 1),
        listOf(RecyclingProductItem(
            DomainRecyclingProduct(
                id = id, recyclingId = id, title = title, count = 1.2, countSuffix = Suffix.KILOGRAM,
                idPT = 1, useRelativeTime = true
            ), minutesLeft = 155, progress = .7f
        )),
        listOf(DomainWriteOffTable(
            title = "Молоко", count = 8.0, countSuffix = Suffix.LITERS, productOrigin = ProductOrigin.ADD,
            day = date.dayOfMonth, month = date.monthValue, year = date.year, status = true, note = "", idPT = 1
        ))
    )

    private fun showJournal(onOpen: (Long) -> Unit = {}) {
        val today = LocalDate.now()
        val batches = listOf(batch(3, today, "Творог"), batch(2, today, "Сыр"), batch(1, today.minusDays(1), "Йогурт"))
        compose.setContent {
            FermaCompose2Theme {
                Column(Modifier.safeDrawingPadding()) {
                    JournalSectionTabs(Page.RECYCLING.ordinal) {}
                    RecyclingJournal(batches, false, onOpen, {}, {})
                }
            }
        }
    }

    @Test fun daysCollapseIndependentlyAndKeepCountsAndCardActions() {
        var opened = 0L
        showJournal { opened = it }
        val today = compose.onNode(hasText("Сегодня") and hasText("2 позиции"))
        val yesterday = compose.onNode(hasText("Вчера") and hasText("1 позиция"))
        compose.onNodeWithText("Творог").assertIsDisplayed()
        compose.onNodeWithText("Сыр").assertIsDisplayed()
        capture("expanded")
        today.performClick()
        today.assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        compose.onNodeWithText("Сыр").assertDoesNotExist()
        compose.onNodeWithText("Йогурт").assertIsDisplayed()
        capture("collapsed")
        yesterday.performClick()
        yesterday.assertIsDisplayed()
        compose.onNodeWithText("Йогурт").assertDoesNotExist()
        today.performClick()
        compose.onNodeWithText("Йогурт").assertDoesNotExist()
        compose.onNodeWithText("Сыр").performClick()
        compose.runOnIdle { assertEquals(2L, opened) }
    }

    @Test fun dayHeadersStayCloseToCardsAndMoveSmoothlyInBothDirections() {
        showJournal()
        fun bounds(title: String) = compose.onNode(hasClickAction() and hasText(title))
            .fetchSemanticsNode().boundsInRoot
        val today = bounds("Сегодня")
        val first = bounds("Творог")
        val second = bounds("Сыр")
        val expanded = bounds("Вчера").top
        val maxGap = with(compose.density) { 4.dp.roundToPx().toFloat() }
        assertTrue("Отступ после даты: ${first.top - today.bottom}", first.top - today.bottom in 0f..maxGap)
        assertTrue("Отступ перед датой: ${expanded - second.bottom}", expanded - second.bottom in 0f..maxGap)
        // Интервал списка и отступ карточки округляются до пикселей по отдельности.
        assertEquals(with(compose.density) { 10.dp.roundToPx().toFloat() }, second.top - first.bottom, 1f)

        fun halfway(name: String): Float {
            compose.onNodeWithText("Сегодня").performClick()
            compose.mainClock.advanceTimeBy(144)
            val top = bounds("Вчера").top
            capture(name)
            compose.mainClock.advanceTimeBy(400)
            return top
        }
        compose.mainClock.autoAdvance = false
        try {
            val closing = halfway("collapsing")
            val collapsed = bounds("Вчера").top
            compose.onNodeWithText("Творог").assertDoesNotExist()
            val opening = halfway("expanding")
            compose.onNodeWithText("Творог").assertIsDisplayed()
            assertEquals(expanded, bounds("Вчера").top, 0.5f)
            assertTrue("Сворачивание: $expanded → $closing → $collapsed", closing > collapsed && closing < expanded)
            assertTrue("Раскрытие: $collapsed → $opening → $expanded", opening > collapsed && opening < expanded)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun searchRevealsMatchesAndRestoresCollapsedDaysWhenClosed() {
        showJournal()
        compose.onNodeWithText("Сегодня").performClick()
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("твор")
        compose.onNode(hasText("Сегодня") and hasText("1 позиция")).assertIsDisplayed()
        compose.onNodeWithText("Вчера").assertDoesNotExist()
        compose.onNodeWithText("Творог").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        compose.onNode(hasText("Сегодня") and hasText("2 позиции")).assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        compose.onNodeWithText("Йогурт").assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun productionRestoresCollapsedDaysAndCountsNewEntriesOnlyInDetails() {
        val today = LocalDate.now()
        fun milk(id: Long, date: LocalDate) = DomainAddItemDto2(
            id, "Молоко", 8.0, Suffix.LITERS, date.dayOfMonth, date.monthValue, date.year
        )
        var rows by mutableStateOf(listOf(milk(2, today), milk(1, today.minusDays(1))))
        var details by mutableStateOf(true)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            FermaCompose2Theme {
                Column(Modifier.safeDrawingPadding()) {
                    val state = key(details) { rememberLazyListState() }
                    val groups = rows.groupBy { it.title }.map { (title, items) ->
                        mapperToBrieflyItem(title, items, DomainSettings())
                    }
                    JournalSectionTabs(Page.ADD.ordinal) {}
                    TopAppBarNavigationNew(Page.ADD, "", details, {}, { details = it },
                        TopAppBarDefaults.enterAlwaysScrollBehavior(), state)
                    AddContainer2(
                        modifier = Modifier.padding(horizontal = 16.dp), listState = state,
                        iconRes = R.drawable.icon_add_product, details = details, isArchive = false,
                        itemList = rows, searchList = rows, brieflyList = groups, searchBrieflyList = groups,
                        onDetailsCardClick = {}, onEditClick = {}, onDeleteClick = {}, onDetailsClick = {},
                        recyclingItems = emptyList(), onRecyclingClick = { _, _ -> }
                    )
                }
            }
        }
        compose.onNode(hasText("Сегодня") and hasText("1 позиция")).performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { rows = listOf(milk(3, today).copy(title = "Сыр", count = 1.2, countSuffix = Suffix.KILOGRAM)) + rows }
        val header = compose.onNode(hasText("Сегодня") and hasText("2 позиции"))
        header.assertIsDisplayed()
        compose.onNodeWithText("Сыр").assertDoesNotExist()
        header.performClick()
        compose.onNodeWithText("Сыр").assertIsDisplayed()
        capture("production")
        compose.onNodeWithContentDescription("Сгруппировать").performClick()
        compose.onNodeWithText("Сегодня").assertDoesNotExist()
        compose.onNodeWithText("Вчера").assertDoesNotExist()
        compose.onNodeWithText("Молоко").assertIsDisplayed()
    }

    @Test fun longDateAndCountFitAtDoubleFontOnNarrowScreen() {
        val date = LocalDate.of(2021, 9, 29)
        val batches = List(11) { batch(it + 1L, date, "Сыр №${it + 1}") }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                FermaCompose2Theme {
                    Box(Modifier.safeDrawingPadding().width(320.dp)) {
                        RecyclingJournal(batches, false, {}, {}, {})
                    }
                }
            }
        }
        capture("narrow-large")
        for (text in listOf("29 сентября 2021", "11 позиций")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse("$text: ${layout.size}, lines=${layout.lineCount}, width=${layout.didOverflowWidth}, " +
                "height=${layout.didOverflowHeight}", layout.hasVisualOverflow)
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("journalScreens") != "true") return
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "journalScreens")
        directory.mkdirs()
        if (compose.mainClock.autoAdvance) compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}

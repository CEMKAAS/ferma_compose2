package com.zaroslikov.fermacompose2.ui.project.warehouse.warehouseScreen

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.zaroslikov.calendar.domain.CalendarEvent
import com.zaroslikov.calendar.domain.CalendarEventKind
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.WarehouseCard
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WarehouseWidgetsUiTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.of(2026, 12, 26)
    private fun event(title: String, hour: Int) = CalendarEvent(
        id = title, kind = CalendarEventKind.PERSONAL, date = date,
        title = title, time = LocalTime.of(hour, 0)
    )
    private val calendar = WarehouseCalendarPreview(
        today = WarehouseCalendarDay(date, listOf(event("Выдать корм", 9), event("Забрать сено", 17))),
        tomorrowTasks = listOf(event("Заказать сено", 8), event("Сдать молоко", 15))
    )
    private val state = WarehouseState(
        isLoading = false,
        productList = listOf(
            WarehouseItem("Молоко", 18.0, Suffix.LITERS, CountOfWarehouse.Have),
            WarehouseItem("Яйца", 42.0, Suffix.PIECES, CountOfWarehouse.Have),
            WarehouseItem("Творог", 3.5, Suffix.KILOGRAM, CountOfWarehouse.Have),
            WarehouseItem("Списано", 0.0, Suffix.KILOGRAM, CountOfWarehouse.Zero)
        ),
        expensesList = listOf("Банки", "Крышки", "Пакеты").map {
            WarehouseItem(it, 24.0, Suffix.PIECES, CountOfWarehouse.Have)
        },
        foodList = listOf("Зерносмесь", "Сено", "Отруби").mapIndexed { i, name ->
            FoodListUi(i.toLong(), name, null, 2.0, Suffix.KILOGRAM, 0.0, 0.5f, Suffix.RUBLE, 4.0)
        },
        feedSummary = WarehouseFeedSummary(stockKilograms = 6.0, initialKilograms = 12.0)
    )
    private val records = WarehouseWidgetRecords(
        recyclingCount = 2,
        recycling = listOf(
            WidgetRecycling("Сметана", "12:00, 26.12", "Ещё 3 ч", 0.7f),
            WidgetRecycling("Сыр", "18:30, 03.01", "Ещё 8 дн.", 0.3f)
        ),
        tasksCount = 7, tasksToday = 3,
        tasks = listOf(WidgetTask("Проверить поилки", "10:00"), WidgetTask("Сменить подстилку", "14:00"), WidgetTask("Собрать яйца", "18:00")),
        notesCount = 5,
        notes = listOf(WidgetNote("Рецепт творога", "Сегодня"), WidgetNote("Заказ на молоко", "Вчера"), WidgetNote("Закупка сена", "24 дек."))
    )

    @Test
    fun editHeaderRestoresCardsAndCommitsOnlyOnDone() {
        var saved by mutableStateOf(state)
        var saves = 0
        var assistantOpens = 0
        compose.setContent {
            DashboardHost {
                WarehouseDashboard(saved, records, calendar, {}, {}, { assistantOpens++ }, {}, {
                    saves++
                    saved = saved.copy(settings = saved.settings.copy(warehouseCardCodes = it.toCodes()))
                })
            }
        }
        capture("screen")
        val title = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Мой склад").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(title) }
        assertFalse(title.single().isLineEllipsized(0))
        val edit = compose.onNodeWithContentDescription("Настроить карточки")
        edit.performClick()
        compose.onNodeWithText("Виджеты").assertIsDisplayed()
        compose.onNodeWithText("Нажмите на стрелки, чтобы изменить размер").assertDoesNotExist()
        compose.onNodeWithContentDescription("Помощник").assertDoesNotExist()
        compose.onNodeWithContentDescription("Добавить виджет").performClick()
        compose.onNodeWithText("Все виджеты на экране").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить «Товары»").assertDoesNotExist()
        capture("all-added", dialog = true)
        pressBack()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithContentDescription("Изменить размер «Продукция»").performClick()
        capture("editor")
        compose.onNodeWithContentDescription("Скрыть карточку «Товары»").performScrollTo().performClick()
        compose.onNodeWithText("Товары").assertDoesNotExist()
        compose.onNodeWithContentDescription("Добавить виджет").performClick()
        compose.onNodeWithContentDescription("Добавить «Товары»").performClick()
        compose.onNodeWithText("Средний").performScrollTo().performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, saves)
            saved = saved.copy(isLoading = true)
        }
        val done = compose.onNodeWithContentDescription("Готово")
        done.assertIsNotEnabled()
        compose.onNodeWithContentDescription("Добавить виджет").assertIsNotEnabled()
        compose.runOnIdle { saved = saved.copy(isLoading = false) }
        done.performClick()
        edit.assertIsDisplayed()
        compose.onNodeWithText("Творог").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Товары").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Помощник").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, saves)
            assertEquals(1, assistantOpens)
            assertEquals(WarehouseCardSize.LARGE, saved.visibleLayout.sizeOf(WarehouseCard.PRODUCTION))
        }
        capture("saved")
    }

    @Test
    fun pickerSlidesToSizesAndBackInSameSheet() {
        compose.setContent {
            FermaCompose2Theme {
                WarehouseWidgetPicker(listOf(WarehouseCard.FEED), state, records, calendar, { _, _ -> }, {})
            }
        }
        val feed = compose.onNodeWithContentDescription("Добавить «Корм»")
        val small = compose.onNodeWithText("Маленький")
        fun assertSliding() {
            compose.onNode(isDialog()).assertExists()
            feed.assertIsNotEnabled()
            small.assertIsNotEnabled()
            compose.onNodeWithContentDescription("Закрыть").assertIsEnabled()
        }
        val start = feed.assertIsDisplayed().getUnclippedBoundsInRoot().left
        compose.mainClock.autoAdvance = false
        feed.performClick()
        compose.mainClock.advanceTimeBy(110)
        assertSliding()
        assertTrue("Список уходит влево", feed.getUnclippedBoundsInRoot().left < start - 2.dp)
        capture("picker-forward", dialog = true)
        compose.mainClock.advanceTimeBy(400)
        feed.assertDoesNotExist()
        val end = small.assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot().left

        compose.onNodeWithContentDescription("Назад").performClick()
        compose.mainClock.advanceTimeBy(110)
        assertSliding()
        assertTrue("Размеры уходят вправо", small.getUnclippedBoundsInRoot().left > end + 2.dp)
        capture("picker-back", dialog = true)
        compose.mainClock.advanceTimeBy(400)
        small.assertDoesNotExist()
        assertEquals(start.value, feed.assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot().left.value, 1f)
    }

    @Test
    fun pickerOffersOnlyMissingWidgetsAndSavesLargeFeedBelowCalendar() {
        val visible = WarehouseCard.defaultOrder - setOf(WarehouseCard.GOODS, WarehouseCard.FEED)
        val settings = state.settings.copy(warehouseCardCodes = visible.map { it.code })
        var saved by mutableStateOf(state.copy(settings = settings))
        compose.setContent {
            DashboardHost {
                WarehouseDashboard(saved, records, calendar, {}, {}, {}, {}, onSave = {
                    saved = saved.copy(settings = saved.settings.copy(warehouseCardCodes = it.toCodes()))
                })
            }
        }
        compose.onNodeWithContentDescription("Настроить карточки").performClick()
        val add = compose.onNodeWithContentDescription("Добавить виджет")
        add.performClick()
        compose.onNodeWithText("Добавить виджет").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить «Продукция»").assertDoesNotExist()
        compose.onNodeWithContentDescription("Добавить «Товары»").assertIsDisplayed().assert(hasText("Товары"))
        val feed = compose.onNodeWithContentDescription("Добавить «Корм»")
        feed.assertIsDisplayed().assert(hasText("Корм"))
        capture("picker", dialog = true)
        feed.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        capture("picker-pressed", dialog = true)
        feed.performTouchInput { up() }
        compose.onNodeWithText("Размер виджета").assertIsDisplayed()
        compose.onNodeWithText("Маленький").assertIsDisplayed()
        compose.onNodeWithText("Средний").assertIsDisplayed()
        compose.onNodeWithText("Корм").assertDoesNotExist()
        val sizeButton = hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        fun optionWidth(label: String) = compose.onNode(sizeButton and hasText(label)).getUnclippedBoundsInRoot().let {
            (it.right - it.left).value
        }
        assertEquals(optionWidth("Маленький"), optionWidth("Средний"), 1f)
        assertTrue(optionWidth("Большой") >= 2 * optionWidth("Средний") - 1f)
        capture("sizes", dialog = true)
        val label = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Маленький", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(label) }
        assertEquals(1, label.single().lineCount)
        val large = compose.onNodeWithText("Большой").performScrollTo()
        large.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        capture("size-pressed", dialog = true)
        large.performTouchInput { up() }
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("Отруби").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertFalse(WarehouseCard.FEED in saved.visibleLayout.cards) }
        capture("added")
        add.performClick()
        feed.assertDoesNotExist()
        compose.onNodeWithContentDescription("Добавить «Товары»").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNodeWithContentDescription("Готово").performClick()
        compose.onNodeWithText("Мой склад").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(WarehouseCard.CALENDAR, WarehouseCard.FEED) + visible.drop(1), saved.visibleLayout.cards)
            assertEquals(WarehouseCardSize.LARGE, saved.visibleLayout.sizeOf(WarehouseCard.FEED))
        }
    }

    @Test
    fun emptyDashboardSupportsPickerBackCloseAndDiscardingDraft() {
        val empty = state.copy(settings = state.settings.copy(warehouseCardCodes = emptyList()))
        var saves = 0
        compose.setContent {
            DashboardHost {
                WarehouseDashboard(empty, records, calendar, {}, {}, {}, {}, onSave = { saves++ })
            }
        }
        compose.onNodeWithContentDescription("Настроить карточки").performClick()
        val add = compose.onNodeWithContentDescription("Добавить виджет")
        val tasks = compose.onNodeWithContentDescription("Добавить «Задачи»")
        add.performClick()
        compose.onNodeWithContentDescription("Добавить «Календарь»").assertIsDisplayed()
        capture("all-available", dialog = true)
        tasks.performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Добавить виджет").assertIsDisplayed()
        tasks.performScrollTo().performClick()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("Задачи").assertDoesNotExist()
        add.performClick()
        tasks.performScrollTo().performClick()
        compose.onNodeWithText("Маленький").performScrollTo().performClick()
        compose.onNodeWithText("Задачи").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Мой склад").assertIsDisplayed()
        compose.onNodeWithText("Задачи").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, saves) }
    }

    @Test
    fun holdingCardThenResizingChangesDetailsAndKeepsNavigationSeparate() {
        var opened: WarehouseCard? = null
        var current by mutableStateOf(WarehouseCardLayout.fromCodes(null))
        var editing by mutableStateOf(false)
        compose.setContent {
            FermaCompose2Theme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    WarehouseCards(current, state, records, calendar, editing, true, { editing = true },
                        { opened = it }, { current = it })
                }
            }
        }
        compose.onNodeWithText("Молоко").assertIsDisplayed()
        compose.onNodeWithText("Творог").assertDoesNotExist()
        compose.onNodeWithText("Списано").assertDoesNotExist()
        capture("default")
        compose.onNodeWithText("Продукция").performTouchInput { longClick() }
        val resize = compose.onNodeWithContentDescription("Изменить размер «Продукция»")
        resize.performClick()
        compose.onNodeWithText("Творог").assertIsDisplayed()
        capture("edit")
        compose.runOnIdle { assertEquals(WarehouseCardSize.LARGE, current.sizeOf(WarehouseCard.PRODUCTION)) }
        resize.performClick()
        compose.onNodeWithText("Молоко").assertDoesNotExist()
        resize.performClick()
        compose.onNodeWithText("Молоко").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(null, opened)
            editing = false
        }
        compose.onNodeWithText("Продукция").performClick()
        compose.runOnIdle { assertEquals(WarehouseCard.PRODUCTION, opened) }
    }

    @Test
    fun resizeButtonOverlaysWidgetWithoutMovingContent() {
        compose.mainClock.autoAdvance = false
        val layout = WarehouseCardLayout.fromCodes(listOf(WarehouseCard.PRODUCTION.code))
        var editing by mutableStateOf(false)
        compose.setContent {
            DashboardHost {
                WarehouseCards(layout, state, records, calendar, editing, true, {}, {}, {})
            }
        }
        fun centerOf(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center
        // Расстояние между центрами не зависит от наклона карточки.
        fun rowSpan() = (centerOf("18 л") - centerOf("Молоко")).getDistance()
        compose.mainClock.advanceTimeBy(320)
        val before = rowSpan()
        compose.runOnIdle { editing = true }
        compose.mainClock.advanceTimeBy(320)
        val resize = compose.onNodeWithContentDescription("Изменить размер «Продукция»").assertIsDisplayed()
        assertEquals(before, rowSpan(), with(compose.density) { 3.dp.toPx() })
        resize.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(240)
        capture("resize-pressed")
        resize.performTouchInput { up() }
    }

    @Test
    fun taskWidgetEditIconsStayVisibleOnWhite() {
        compose.mainClock.autoAdvance = false
        var layout by mutableStateOf(WarehouseCardLayout.fromCodes(listOf(WarehouseCard.TASKS.code)))
        compose.setContent {
            DashboardHost {
                WarehouseCards(layout, state, WarehouseWidgetRecords(), null, true, true, {}, {}, { layout = it })
            }
        }
        fun assertWhiteIconOnDark(label: String) {
            val pixels = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
                .captureToImage().toPixelMap()
            // Проверяем сам знак и его фон, исключая тень и белую обводку кнопки.
            val xs = pixels.width / 5 until pixels.width * 4 / 5
            val ys = pixels.height / 5 until pixels.height * 4 / 5
            var dark = 0
            var light = 0
            for (y in ys) for (x in xs) {
                val brightness = pixels[x, y].luminance()
                if (brightness < 0.2f) dark++
                if (brightness > 0.7f) light++
            }
            val area = xs.count() * ys.count()
            assertTrue("$label: тёмных пикселей $dark, светлых $light из $area", dark > area / 2 && light > area * 0.02f)
        }
        val resize = "Изменить размер «Задачи»"
        for (size in listOf(WarehouseCardSize.SMALL, WarehouseCardSize.MEDIUM, WarehouseCardSize.LARGE)) {
            compose.mainClock.advanceTimeBy(320)
            compose.runOnIdle { assertEquals(size, layout.sizeOf(WarehouseCard.TASKS)) }
            if (size == WarehouseCardSize.MEDIUM) capture("task-edit")
            assertWhiteIconOnDark("Скрыть карточку «Задачи»")
            assertWhiteIconOnDark(resize)
            if (size != WarehouseCardSize.LARGE) compose.onNodeWithContentDescription(resize).performClick()
        }
    }

    @Test
    fun hideButtonStaysAtTopLeftAndResizeAtBottomRightForEverySize() {
        var current by mutableStateOf(WarehouseCardLayout.fromCodes(listOf(WarehouseCard.PRODUCTION.code)))
        compose.setContent {
            FermaCompose2Theme {
                WarehouseCards(current, state, records, calendar, true, true, {}, {}, { current = it })
            }
        }
        for (size in listOf(WarehouseCardSize.MEDIUM, WarehouseCardSize.LARGE, WarehouseCardSize.SMALL)) {
            compose.runOnIdle { assertEquals(size, current.sizeOf(WarehouseCard.PRODUCTION)) }
            val bounds = compose.onNodeWithText("Продукция").fetchSemanticsNode().boundsInRoot
            val hide = compose.onNodeWithContentDescription("Скрыть карточку «Продукция»")
            val resize = compose.onNodeWithContentDescription("Изменить размер «Продукция»")
            val minus = hide.fetchSemanticsNode().boundsInRoot.center
            val arrows = resize.fetchSemanticsNode().boundsInRoot.center
            assertTrue("Минус должен быть сверху слева", minus.x < bounds.left + bounds.width * .25f && minus.y < bounds.center.y)
            assertTrue("Стрелки должны быть снизу справа", arrows.x > bounds.left + bounds.width * .75f && arrows.y > bounds.center.y)
            resize.performClick()
        }
        compose.onNodeWithContentDescription("Скрыть карточку «Продукция»").performClick()
        compose.onNodeWithText("Продукция").assertDoesNotExist()
    }

    @Test
    fun editingUsesIndependentGentleMotionAndSmallerAnglesForWideCards() {
        compose.mainClock.autoAdvance = false
        var current by mutableStateOf(WarehouseCardLayout.fromCodes(listOf("production", "goods")))
        val sample = state.copy(expensesList = state.expensesList.take(1))
        compose.setContent {
            FermaCompose2Theme {
                WarehouseCards(current, sample, records, calendar, true, true, {}, {}, { current = it })
            }
        }
        fun slope(title: String, value: String): Float {
            fun centerOf(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center
            val distance = centerOf(value) - centerOf(title)
            return distance.y / distance.x
        }
        compose.mainClock.advanceTimeBy(320)
        val samples = List(16) {
            compose.mainClock.advanceTimeBy(32)
            slope("Молоко", "18 л") to slope("Банки", "24 шт.")
        }
        assertTrue("Карточки не должны двигаться синхронно", samples.any { abs(it.first - it.second) > .003f })
        val medium = samples.maxOf { abs(it.first) }
        assertTrue("Наклон средней карточки должен оставаться лёгким", medium in 0.005f..0.018f)
        val steps = samples.zipWithNext { a, b -> b.first - a.first }
        assertTrue("Рывок в движении карточки: $steps", steps.all { abs(it) < medium * .65f })
        compose.runOnIdle { current = current.resize(WarehouseCard.PRODUCTION) }
        compose.mainClock.advanceTimeBy(320)
        val wide = List(16) {
            compose.mainClock.advanceTimeBy(32)
            abs(slope("Молоко", "18 л"))
        }.max()
        assertTrue("У широкой карточки наклон меньше", wide > .002f && wide < medium * .8f)
    }

    @Test
    fun idleWidgetRocksOnlyWhileEditingAndStopsDuringDrag() {
        compose.mainClock.autoAdvance = false
        var editing by mutableStateOf(true)
        val layout = WarehouseCardLayout.fromCodes(listOf(WarehouseCard.PRODUCTION.code))
        compose.setContent {
            FermaCompose2Theme {
                WarehouseCards(layout, state, records, calendar, editing, true, {}, {}, {})
            }
        }

        // Перепад высоты между названием и остатком в одной строке показывает наклон карточки.
        fun tilts(): List<Float> {
            val names = compose.onAllNodesWithText("Молоко", useUnmergedTree = true).fetchSemanticsNodes()
            val amounts = compose.onAllNodesWithText("18 л", useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(names.size, amounts.size)
            return names.zip(amounts) { name, amount -> amount.boundsInRoot.center.y - name.boundsInRoot.center.y }
        }
        fun tilt() = tilts().single()

        fun assertDragIsLevel() {
            val angles = tilts()
            // Проверяем и исходную карточку, и копию под пальцем.
            assertEquals(2, angles.size)
            angles.forEach { assertEquals(0f, it, 1f) }
        }
        fun assertRocking() {
            compose.mainClock.advanceTimeBy(200)
            val samples = List(8) {
                compose.mainClock.advanceTimeBy(64)
                tilt()
            }
            assertTrue("Наклон должен меняться в обе стороны: $samples", samples.min() < 0f && samples.max() > 0f)
        }
        assertRocking()

        val card = compose.onNodeWithText("Продукция")
        card.performTouchInput {
            down(center)
            moveBy(Offset(width * 0.3f, 0f))
        }
        compose.mainClock.advanceTimeBy(48)
        assertDragIsLevel()
        compose.mainClock.advanceTimeBy(220)
        assertDragIsLevel()
        compose.onRoot().performTouchInput { up() }
        assertRocking()

        compose.runOnIdle { editing = false }
        compose.mainClock.advanceTimeBy(240)
        assertEquals(0f, tilt(), 1f)
        compose.mainClock.advanceTimeBy(220)
        assertEquals(0f, tilt(), 1f)
    }

    @Test
    fun dragAcrossAnotherWideCardPreservesSizes() {
        var current by mutableStateOf(WarehouseCardLayout.fromCodes(null).resize(WarehouseCard.PRODUCTION))
        compose.setContent {
            FermaCompose2Theme {
                WarehouseCards(current, state, records, calendar, true, true, {}, {}, { current = it })
            }
        }
        val start = compose.onNodeWithText("Продукция").fetchSemanticsNode().boundsInRoot.center
        val dest = compose.onNodeWithContentDescription("Календарь").fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput {
            swipe(start, Offset(dest.center.x, dest.top + dest.height * 0.3f), 500)
        }
        compose.runOnIdle {
            assertEquals(listOf(WarehouseCard.PRODUCTION, WarehouseCard.CALENDAR), current.wideCards)
            assertEquals(current, WarehouseCardLayout.fromCodes(current.toCodes()))
        }
    }

    @Test
    fun eachSizePresentsDistinctDetailsForAllWidgets() {
        var size by mutableStateOf(WarehouseCardSize.SMALL)
        compose.setContent {
            FermaCompose2Theme {
                val layout = remember(size) {
                    var current = WarehouseCardLayout.fromCodes(null)
                    for (card in WarehouseCard.entries) {
                        repeat(2) { if (current.sizeOf(card) != size) current = current.resize(card) }
                    }
                    current
                }
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    WarehouseCards(layout, state, records, calendar, false, true, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("2 события").assertIsDisplayed()
        compose.onNodeWithText("12:00, 26.12").assertIsDisplayed()
        compose.onNodeWithText("6 кг").assertIsDisplayed()
        capture("small")
        val right = compose.onNodeWithText("Продукция").getUnclippedBoundsInRoot()
        if ((right.right - right.left).value >= 180 && compose.density.fontScale == 1f) {
            val left = compose.onNodeWithContentDescription("Открыть календарь").getUnclippedBoundsInRoot()
            assertEquals(right.bottom - right.top, left.bottom - left.top)
        }
        compose.runOnIdle { size = WarehouseCardSize.MEDIUM }
        for (text in listOf("Выдать корм", "Молоко", "Сметана", "Крышки", "50 %", "Рецепт творога", "Сменить подстилку")) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
        capture("medium")
        compose.runOnIdle { size = WarehouseCardSize.LARGE }
        for (text in listOf("Сдать молоко", "Творог", "Сыр", "Пакеты", "Отруби", "Закупка сена", "Собрать яйца")) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            if (text == "Сыр") capture("large-top")
        }
        capture("large-bottom")
    }

    @Test
    fun noTomorrowTasksShowsCurrentMonthAndOverflowCount() {
        compose.setContent {
            FermaCompose2Theme {
                WarehouseCalendarPreviewCardContent(
                    calendar.copy(today = calendar.today.copy(remainingCount = 4), tomorrowTasks = emptyList()),
                    WarehouseCardSize.LARGE
                )
            }
        }
        compose.onNodeWithText("Ещё 4").assertIsDisplayed()
        compose.onNodeWithText("ДЕКАБРЬ").assertIsDisplayed()
        compose.onNodeWithText("31").assertIsDisplayed()
        compose.onNodeWithText("ЗАВТРА").assertDoesNotExist()
        capture("month")
    }

    @Composable
    private fun DashboardHost(content: @Composable () -> Unit) {
        FermaCompose2Theme {
            // В приложении отступ от строки состояния задаёт внешний Scaffold.
            Box(Modifier.fillMaxSize().background(Color.White).statusBarsPadding()) { content() }
        }
    }

    private fun capture(name: String, dialog: Boolean = false) {
        if (InstrumentationRegistry.getArguments().getString("widgetScreens") != "true") return
        val bitmap = if (dialog) {
            compose.waitForIdle()
            checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        } else compose.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.filesDir.resolve("widget-$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}

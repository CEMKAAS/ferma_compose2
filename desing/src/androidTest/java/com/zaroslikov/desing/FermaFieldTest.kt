package com.zaroslikov.desing

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zaroslikov.desing.components.feature.FermaFieldIcon
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.components.feature.FermaSwitch
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.FermaCompose2Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FermaFieldTest {
    @get:Rule val compose = createComposeRule()

    private fun SemanticsNodeInteraction.assertFieldBackground(expected: Color) {
        val pixels = captureToImage().toPixelMap()
        // Свободная область между текстом и значком, выше сообщения об ошибке.
        assertEquals(expected, pixels[pixels.width * 2 / 3, pixels.height / 3])
    }

    @Test
    fun focusChangesTheFieldBackground() {
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) { FermaTextField("2", {}, "Количество") }
        }
        val field = compose.onNodeWithText("Количество")
        field.assertFieldBackground(Color(0xFFF6F8F9))
        field.performClick().assertIsFocused().assertFieldBackground(Color(0xFFEAF7F3))
    }

    @Test
    fun changingThemePreservesFocusedDraftAndUpdatesTheFieldPalette() {
        var dark by mutableStateOf(false)
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark) {
                var name by remember { mutableStateOf("") }
                Column {
                    FermaTextField(name, { name = it }, "Название")
                    FermaTextField("2", {}, "Количество")
                }
            }
        }
        val name = compose.onNodeWithText("Название")
        name.performTextInput("Овёс")
        compose.runOnIdle { dark = true }
        name.assertIsFocused()
        compose.onNodeWithText("Овёс").assertIsDisplayed()
        compose.onNodeWithText("Количество").assertFieldBackground(Color(0xFF303030))
        compose.runOnIdle { dark = false }
        name.assertIsFocused().assertFieldBackground(Color(0xFFEAF7F3))
        compose.onNodeWithText("Овёс").assertIsDisplayed()
    }

    @Test
    fun errorMessageAppearsBelowTheTintedField() {
        val message = "Укажите количество"
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) {
                FermaTextField("2", {}, "Количество", isError = true, errorText = message)
            }
        }
        val field = compose.onNodeWithText("Количество")
        field.assertFieldBackground(Color(0xFFFFF0EE))
        val error = compose.onNodeWithText(message, useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(error.top >= field.getUnclippedBoundsInRoot().top + 58.dp)
    }

    @Test
    fun disabledAndCalculatedAmountsHaveDistinctBackgrounds() {
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) {
                Column {
                    FermaTextField("2", {}, "Цена", enabled = false, suffix = "₽")
                    FermaTextField("4", {}, "Сумма", calculated = true, suffix = "₽")
                }
            }
        }
        compose.onNodeWithText("Цена").assertIsNotEnabled().assertFieldBackground(Color(0xFFEFF2F3))
        compose.onNodeWithText("Сумма").assertFieldBackground(Color(0xFFE5F7F1))
    }

    @Test
    fun emptyFieldShowsLabelAndHintBeforeFocus() {
        var value by mutableStateOf("")
        compose.setContent {
            FermaCompose2Theme {
                FermaTextField(
                    value, { value = it }, "Название",
                    placeholder = "Введите название"
                )
            }
        }
        compose.onNodeWithText("Введите название").assertIsDisplayed()
        val name = compose.onNode(hasSetTextAction() and hasText("Название"))
        name.assertHeightIsEqualTo(58.dp)
        name.performTextInput("Молоко")
        compose.onNodeWithText("Введите название").assertDoesNotExist()
        compose.onNodeWithText("Молоко").assertIsDisplayed()
        name.assertHeightIsEqualTo(58.dp)
    }

    @Test
    fun narrowFormWithDoubleFontWrapsEditableValuesAndHints() {
        var category by mutableStateOf("Молочная продукция")
        val hint = "Выберите покупателя"
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 2f)
            CompositionLocalProvider(LocalDensity provides density) {
                FermaCompose2Theme {
                    Column(Modifier.width(288.dp)) {
                        FermaTextField(
                            category, { category = it }, "Категория", fieldIcon = FermaFieldIcon.Dropdown
                        )
                        FermaTextField("", {}, "Покупатель", placeholder = hint, fieldIcon = FermaFieldIcon.Dropdown)
                    }
                }
            }
        }
        for (text in listOf(category, hint)) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertTrue(text, layout.lineCount > 1)
            assertFalse(text, layout.hasVisualOverflow)
            assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        }
        compose.onNodeWithText(category).performTextReplacement("Новая\nкатегория")
        compose.runOnIdle { assertEquals("Новая категория", category) }
    }

    @Test
    fun enterAndTabMoveBetweenEditableDropdownsWithoutChangingText() {
        var first by mutableStateOf("Молочная продукция")
        var second by mutableStateOf("Покупатель")
        val next = KeyboardOptions(imeAction = ImeAction.Next)
        compose.setContent {
            FermaCompose2Theme {
                Column {
                    FermaTextField(
                        first, { first = it }, "Категория",
                        keyboardOptions = next, fieldIcon = FermaFieldIcon.Dropdown
                    )
                    FermaTextField(
                        second, { second = it }, "Имя",
                        keyboardOptions = next, fieldIcon = FermaFieldIcon.Dropdown
                    )
                    FermaTextField("", {}, "Заметка")
                }
            }
        }
        compose.onNodeWithText("Категория").performClick().assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText("Имя").assertIsFocused()
            .performKeyInput { pressKey(Key.Tab) }
        compose.onNodeWithText("Заметка").assertIsFocused()
        compose.runOnIdle {
            assertEquals("Молочная продукция", first)
            assertEquals("Покупатель", second)
        }
    }

    @Test
    fun noteKeepsSpaceForSeveralLines() {
        var value by mutableStateOf("")
        compose.setContent {
            FermaCompose2Theme {
                FermaTextField(
                    value, { value = it }, "Примечание",
                    singleLine = false, minLines = 3, placeholder = "Добавьте подробности"
                )
            }
        }
        val note = compose.onNode(hasSetTextAction())
        note.assertHeightIsEqualTo(110.dp)
        note.performTextInput("Утренний надой\nВечерний надой")
        compose.onNodeWithText("Утренний надой\nВечерний надой").assertIsDisplayed()
        note.assertHeightIsEqualTo(110.dp)
    }

    @Test
    fun twoAndThreeOptionsShareTheSameHeightAndExposeSelection() {
        var selected by mutableIntStateOf(0)
        compose.setContent {
            FermaCompose2Theme {
                Column {
                    FermaSegmentedButtons(
                        listOf("Одна особь", "Группа"), selected, { selected = it },
                        modifier = Modifier.width(296.dp).testTag("animals")
                    )
                    FermaSegmentedButtons(
                        listOf("Мини", "Стандарт", "Подробный"), 1, {},
                        modifier = Modifier.width(304.dp).testTag("format")
                    )
                }
            }
        }
        compose.onNodeWithTag("animals").assertWidthIsEqualTo(296.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("format").assertWidthIsEqualTo(304.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithText("Одна особь").assertIsSelected()
        compose.onNodeWithText("Группа").assertIsNotSelected().performClick().assertIsSelected()
        compose.onNodeWithText("Одна особь").assertIsNotSelected()
        compose.onNodeWithText("Стандарт").assertIsSelected()
    }

    @Test
    fun largeQrOptionsKeepWholeWordsAndStaySelectable() {
        val options = listOf("Мини", "Стандарт", "Подробный")
        var index by mutableIntStateOf(1)
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 2f)
            CompositionLocalProvider(LocalDensity provides density) {
                FermaCompose2Theme {
                    FermaSegmentedButtons(options, index, { index = it }, Modifier.width(288.dp), compact = true)
                }
            }
        }
        val bounds = options.map { text ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(text, 1, layout.lineCount)
            assertFalse("$text: ${layout.size}, ${layout.multiParagraph.width} × ${layout.multiParagraph.height}",
                layout.hasVisualOverflow)
            compose.onNodeWithText(text).assertIsDisplayed().getUnclippedBoundsInRoot()
        }
        assertTrue(bounds.zipWithNext().all { (first, second) -> first.bottom <= second.top })
        compose.onNodeWithText("Подробный").performClick().assertIsSelected()
        compose.onNodeWithText("Стандарт").assertIsNotSelected()
    }

    @Test
    fun scrollingChartOptionsKeepTheirIntrinsicWidth() {
        compose.setContent {
            FermaCompose2Theme {
                FermaSegmentedButtons(
                    listOf("Закупки", "Продажи", "Себестоимость", "Прибыль"), 0, {},
                    Modifier.width(240.dp).horizontalScroll(rememberScrollState()).width(IntrinsicSize.Max)
                )
            }
        }
        val first = compose.onNodeWithText("Закупки").getUnclippedBoundsInRoot()
        val last = compose.onNodeWithText("Прибыль").getUnclippedBoundsInRoot()
        assertEquals(first.top, last.top)
        assertTrue(last.right - first.left > 240.dp)
    }

    @Test
    fun searchClearsAndRestoresHintWithoutLosingItsInputAction() {
        var value by mutableStateOf("")
        compose.setContent {
            FermaCompose2Theme {
                FermaSearchField(value, { value = it }, "Поиск")
            }
        }
        val search = compose.onNodeWithContentDescription("Поиск")
        search.assertHeightIsEqualTo(48.dp)
        search.performTextInput("Овёс")
        search.assertHeightIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        compose.onNodeWithText("Поиск").assertIsDisplayed()
        compose.onNodeWithContentDescription("Очистить поиск").assertDoesNotExist()
        search.performTextInput("Сено")
        compose.runOnIdle { assertEquals("Сено", value) }
        search.performTextClearance()
        compose.runOnIdle { assertEquals("", value) }
    }

    @Test
    fun pickerHasOneClickActionAndNoTextEditor() {
        var taps = 0
        compose.setContent {
            FermaCompose2Theme {
                FermaTextField(
                    "08:30", {}, "Время", fieldIcon = FermaFieldIcon.Time, onClick = { taps++ }
                )
            }
        }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Время").performClick()
        compose.onNodeWithText("08:30").performClick()
        compose.runOnIdle { assertEquals(2, taps) }
    }

    @Test
    fun unavailableOptionStaysDisabledUntilTheSettingChanges() {
        var enabled by mutableStateOf(false)
        var index by mutableIntStateOf(0)
        compose.setContent {
            FermaCompose2Theme {
                Column {
                    FermaSwitch(enabled, { enabled = it }, Modifier.testTag("allow"))
                    FermaSegmentedButtons(
                        listOf("План", "Факт"), index, { index = it },
                        optionEnabled = { it == 0 || enabled }
                    )
                }
            }
        }
        compose.onNodeWithText("Факт").assertIsNotEnabled()
        compose.onNodeWithTag("allow").performClick()
        compose.onNodeWithText("Факт").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(1, index) }
    }
}

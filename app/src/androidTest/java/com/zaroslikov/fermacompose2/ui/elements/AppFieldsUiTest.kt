package com.zaroslikov.fermacompose2.ui.elements

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.ui.chat.ActionEditForm
import com.zaroslikov.assistant.ui.components.ActionEditSheet
import com.zaroslikov.crm.data.room.database.CrmDatabase
import com.zaroslikov.crm.data.room.repository.CrmClientRepositoryImpl
import com.zaroslikov.crm.data.room.repository.CrmContactRepositoryImpl
import com.zaroslikov.crm.domain.model.CrmContactType
import com.zaroslikov.crm.ui.client_edit.CrmClientEditIntent
import com.zaroslikov.crm.ui.client_edit.CrmClientEditScreen
import com.zaroslikov.crm.ui.client_edit.CrmClientEditState
import com.zaroslikov.crm.ui.client_edit.CrmClientEditViewModel
import com.zaroslikov.crm.ui.navigation.CrmClientEditDestination
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalTable
import com.zaroslikov.domain.models.enums.FilterDate
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextAnimalBreedNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextBuyerNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCategoryNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextCountNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextDateNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextFilterNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextNoteNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.OutlinedTextVaccinationNew
import com.zaroslikov.fermacompose2.ui.elements.TextField.TimeOutlinedTextFieldNew
import com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry.EntryBookmarkIntent
import com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry.EntryBookmarkTwoScreen
import com.zaroslikov.fermacompose2.ui.incubator_project.bookmark.entry.ParameterDay
import com.zaroslikov.fermacompose2.ui.project.sections.animal.group.GroupSexCountFields
import com.zaroslikov.fermacompose2.ui.project.sections.animal.group.isSexSplitExceeding
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.PregnancyStartSheet
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.newStartForm
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.reduce
import com.zaroslikov.fermacompose2.ui.project.sections.animal.pregnancy.resolveSire
import com.zaroslikov.fermacompose2.ui.project.sections.feed.PortionValue
import com.zaroslikov.fermacompose2.ui.warehouse.CurrencySettingsCard
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.TimeZone

class AppFieldsUiTest {
    @get:Rule val compose = createComposeRule()

    private fun form(horizontalPadding: Dp = 16.dp, content: @Composable () -> Unit) {
        compose.setContent {
            FermaCompose2Theme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState())
                            .testTag("form").background(Color(0xFFF2F6F6))
                            .padding(horizontal = horizontalPadding, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) { content() }
                }
            }
        }
    }

    private fun capture(name: String, wholeScreen: Boolean = false, dialogTitle: String? = null) {
        if (InstrumentationRegistry.getArguments().getString("fieldScreens") != "true") return
        val files = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val target = when {
            dialogTitle != null -> compose.onNode(isDialog() and hasAnyDescendant(hasText(dialogTitle)))
            wholeScreen -> compose.onRoot()
            else -> compose.onNodeWithTag("form")
        }
        val image = target.captureToImage().asAndroidBitmap()
        File(files, "fields").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test
    fun quantityShowsHintThenValidationWithoutLosingInput() {
        var quantity by mutableStateOf("")
        var invalid by mutableStateOf(false)
        form {
            FermaSearchField("", {}, "Поиск по сырью и продукции")
            OutlinedTextCategoryNew("Молочная продукция", {}, listOf("Молочная продукция", "Мясо"))
            OutlinedTextDateNew("19.12.2026", {})
            TimeOutlinedTextFieldNew("08:30", {}, intRes = R.string.pregnancy_day_note_time, enable = false)
            OutlinedTextCountNew(
                value = quantity, onValueChange = { quantity = it }, suffix = null, isError = invalid
            )
            FermaTextField("250", {}, "Сумма", suffix = "₽", calculated = true, readOnly = true)
            OutlinedTextNoteNew("Утренний надой", {})
        }
        val field = compose.onNode(hasSetTextAction() and hasText("Количество*"))
        field.performScrollTo()
        compose.onNodeWithText("Введите").assertIsDisplayed()
        capture("empty-quantity")
        field.performTextReplacement("2")
        compose.onNodeWithText("Введите").assertDoesNotExist()
        capture("focused-quantity")
        compose.runOnIdle { invalid = true }
        compose.onNodeWithText("Укажите количество").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2").assertIsDisplayed()
        capture("invalid-quantity")
        compose.runOnIdle { invalid = false }
        compose.onNodeWithText("Укажите количество").assertDoesNotExist()
        compose.runOnIdle { assertEquals("2", quantity) }
    }

    @Test
    fun mainFormKeepsChoicesAndTextIndependent() {
        var mode by mutableIntStateOf(0)
        var format by mutableIntStateOf(1)
        var category by mutableStateOf("Молочная продукция")
        var name by mutableStateOf("Молоко")
        var buyer by mutableStateOf("")
        var note by mutableStateOf("")
        var period by mutableStateOf(FilterDate.ALL_TIME)
        form {
            FermaSegmentedButtons(
                listOf(stringResource(R.string.ration_button_one), stringResource(R.string.ration_button_many)),
                mode, { mode = it }
            )
            FermaTextField(name, { name = it }, "Название", placeholder = "Введите название")
            OutlinedTextCategoryNew(category, { category = it }, listOf("Молочная продукция", "Мясо"))
            OutlinedTextDateNew("19.12.2026", {})
            TimeOutlinedTextFieldNew("08:30", {}, intRes = R.string.pregnancy_day_note_time)
            OutlinedTextBuyerNew(buyer, { buyer = it }, listOf("Анна", "Борис"))
            OutlinedTextNoteNew(note, { note = it })
            FermaSegmentedButtons(
                listOf(
                    stringResource(R.string.qr_code_type_mini),
                    stringResource(R.string.qr_code_type_standard),
                    stringResource(R.string.qr_code_type_full)
                ),
                format, { format = it }, compact = true
            )
            OutlinedTextFilterNew(period, "", { period = it }, listOf(FilterDate.ALL_TIME, FilterDate.MONTH))
        }
        compose.onNodeWithText("19 декабря 2026").assertIsDisplayed()
        compose.onNodeWithText("08:30").assertIsDisplayed()
        compose.onNodeWithText("Выберите покупателя").assertIsDisplayed()
        compose.onNodeWithText("Стандарт").assertIsSelected()
        capture("fields")
        compose.onNodeWithText("Добавьте подробности").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Группа").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Подробный").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Всё время").performScrollTo()
        capture("format")
        compose.onNodeWithText("Всё время").performTouchInput { click() }
        compose.onNodeWithText("Месяц").performClick()
        compose.onNode(hasSetTextAction() and hasText("Название")).performScrollTo().performTextReplacement("")
        compose.onNodeWithText("Введите название").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("Примечание")).performScrollTo().performTextReplacement("Утренний надой")
        compose.runOnIdle {
            assertEquals(FilterDate.MONTH, period)
            assertEquals("Утренний надой", note)
            assertEquals("", name)
            assertEquals("Молочная продукция", category)
            assertEquals(1, mode)
            assertEquals(2, format)
        }
    }

    @Test
    fun calendarConfirmationPreservesDayInMoscowAndDismissalDoesNotEdit() {
        val originalZone = TimeZone.getDefault()
        var date by mutableStateOf("19.12.2026")
        var changes = 0
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
            form {
                OutlinedTextDateNew(date, {
                    date = it
                    changes++
                }, isLimit = false)
            }
            compose.onNodeWithText("19 декабря 2026").performClick()
            compose.onNodeWithText("Отменить").performClick()
            compose.runOnIdle { assertEquals(0, changes) }
            compose.onNodeWithText("19 декабря 2026").performClick()
            compose.onNodeWithText("Принять").performClick()
            compose.runOnIdle {
                assertEquals(1, changes)
                assertEquals("19.12.2026", date)
            }
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    @Test
    fun assistantSupportsTypingAndPickingTheSameDate() {
        var draft by mutableStateOf(
            ActionEditForm(
                messageId = 1L,
                command = ParsedCommand.AddProduction("Молоко", 4.0, Suffix.LITERS, LocalDate.of(2026, 5, 2)),
                title = "Молоко", count = "4", unitSuffix = Suffix.LITERS, date = "02.05.2026"
            )
        )
        compose.setContent {
            FermaCompose2Theme {
                ActionEditSheet(draft, onChange = { draft = it }, onDismiss = {}, onSave = {})
            }
        }
        val date = compose.onNode(hasSetTextAction() and hasText("Дата"))
        fun openCalendar() {
            // Системная клавиатура сдвигает шторку уже после завершения композиции.
            compose.waitForIdle()
            InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
            compose.onNodeWithContentDescription("Открыть календарь")
                .performScrollTo().assertIsDisplayed().performTouchInput { click() }
            compose.waitUntil(10_000) { compose.onNodeWithText("Установка даты").isDisplayed() }
            date.assertIsNotFocused()
        }
        date.performScrollTo().performClick().performTextReplacement(" 13.06.2026 ")
        openCalendar()
        capture("assistant-date", dialogTitle = "Установка даты")
        compose.onNodeWithText("Принять").performClick()
        compose.onNodeWithText("13.06.2026").performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("13.06.2026", draft.date)
            assertEquals("Молоко", draft.title)
            assertEquals("4", draft.count)
        }
        date.performTextReplacement("01.01.1820")
        openCalendar()
        compose.onNodeWithText("Принять").performClick()
        compose.runOnIdle { assertEquals("01.01.1820", draft.date) }
    }

    @Test
    fun incubatorChangesOnlyTheTemperatureOfTheSelectedDay() {
        var day by mutableStateOf(ParameterDay(18, "37.3", "60", "2 - 3", "2 x 20"))
        val previous = ParameterDay(17, "37.5", "66", "2 - 3", "2 x 5")
        form(horizontalPadding = 0.dp) {
            EntryBookmarkTwoScreen(
                bookmarkList = emptyList(), indexBookmark = 1L, isTemplatesPlan = true,
                isAutoOver = false, isAutoAiring = false, parametersDayList = listOf(previous, day)
            ) {
                if (it is EntryBookmarkIntent.TempChanged) {
                    assertEquals(1, it.index)
                    day = day.copy(temp = it.value)
                }
            }
        }
        capture("incubator")
        val cells = compose.onAllNodes(hasSetTextAction())
        val count = cells.fetchSemanticsNodes().size
        assertEquals(8, count)
        repeat(count) { index ->
            val cell = cells[index].assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            cell.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val textWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            val cellWidth = cell.fetchSemanticsNode().boundsInRoot.width
            assertEquals(1, layout.lineCount)
            assertTrue("${layout.layoutInput.text}: $textWidth > $cellWidth", textWidth <= cellWidth)
        }
        compose.onNodeWithText("37.3").performTextReplacement("37.6")
        compose.onNodeWithText("37.6").assertIsDisplayed()
        compose.onNodeWithText("37.5").assertIsDisplayed()
        compose.runOnIdle { assertEquals("2 x 20", day.airing) }
    }

    @Test
    fun currencySelectionShowsItsNewNameAndSymbol() {
        var currency by mutableStateOf(Suffix.RUBLE)
        form { CurrencySettingsCard(currency) { currency = it } }
        compose.onNodeWithText("Валюта").performClick()
        compose.onNodeWithText("Казахстанский тенге").performScrollTo().performClick()
        compose.onNodeWithText("Российский рубль").assertDoesNotExist()
        compose.onNode(hasText("Казахстанский тенге") and hasText("₸")).assertIsDisplayed()
        capture("currency")
        compose.runOnIdle { assertEquals(Suffix.TENGE, currency) }
    }

    @Test
    fun pregnancySwitchPreservesTheSelectedAnimalWhenReturningFromManualEntry() {
        val candidates = listOf(DomainAnimalTable(id = 9L, name = "Буран"))
        var draft by mutableStateOf(newStartForm(LocalDate.of(2026, 5, 2)))
        compose.setContent {
            FermaCompose2Theme {
                PregnancyStartSheet(
                    form = draft, animalName = "Зорька", sireCandidates = candidates,
                    matingDateError = null, isSireError = false, canConfirm = true, isSaving = false,
                    onEvent = { draft = draft.reduce(it) }
                )
            }
        }
        compose.onNodeWithText("Из хозяйства").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Выберите самца*").performScrollTo().performTouchInput { click() }
        compose.onNodeWithText("Буран").performClick()
        compose.onNodeWithText("Другой").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Имя производителя / ИО*"))
            .performScrollTo().performTextReplacement("Ветер")
        compose.runOnIdle { assertEquals(null to "Ветер", draft.resolveSire(candidates)) }
        compose.onNodeWithText("Из хозяйства").performScrollTo().performClick()
        compose.onNodeWithText("Буран").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(9L to "Буран", draft.resolveSire(candidates)) }
        capture("pregnancy", dialogTitle = "Случка")
    }

    @Test
    fun groupCountKeepsBothLabelsAndRejectsNonDigits() {
        var females by mutableStateOf("8")
        var males by mutableStateOf("4")
        form {
            FermaSegmentedButtons(
                listOf(stringResource(R.string.ration_button_one), stringResource(R.string.ration_button_many)),
                selectedIndex = 1, onSelect = {}
            )
            GroupSexCountFields(
                females = females, males = males, onFemalesChange = { females = it },
                onMalesChange = { males = it }, isError = isSexSplitExceeding(12.0, females, males)
            )
            OutlinedTextVaccinationNew(
                "Первая", {}, listOf("Первая", "Вторая"), isError = false, enable = false
            )
        }
        capture("group")
        compose.onNodeWithText("Первая").assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithText("Вторая").assertDoesNotExist()
        compose.onNodeWithText("Самок").performTextReplacement("9а")
        compose.onNodeWithText("Больше, чем голов в группе").assertIsDisplayed()
        compose.onNodeWithText("Самцов").performTextReplacement("3")
        compose.onNodeWithText("Больше, чем голов в группе").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("9", females)
            assertEquals("3", males)
        }
    }

    @Test
    fun crmClientFormKeepsDateAndContactTypeWhileEditing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, CrmDatabase::class.java).build()
        val vm = compose.runOnIdle {
            CrmClientEditViewModel(
                SavedStateHandle(
                    mapOf(
                        CrmClientEditDestination.itemIdPT to 42L,
                        CrmClientEditDestination.clientId to CrmClientEditState.NEW_CLIENT_ID
                    )
                ),
                CrmClientRepositoryImpl(db, db.crmClientDao()),
                CrmContactRepositoryImpl(db.crmContactDao())
            ).apply { onIntent(CrmClientEditIntent.BirthDateChange("1991-02-13")) }
        }
        try {
            compose.setContent {
                FermaCompose2Theme { CrmClientEditScreen(navigateBack = {}, viewModel = vm) }
            }
            compose.onNodeWithText("Введите имя").assertIsDisplayed()
            compose.onNodeWithText("Имя клиента").performTextReplacement("Анна")
            compose.onNodeWithText("Введите имя").assertDoesNotExist()
            compose.onNodeWithText("VIP").performClick().assertIsSelected()
            compose.onNodeWithText("13 февраля 1991").performClick()
            compose.onNodeWithText("ОК").performClick()
            compose.onNodeWithText("Заметка").performScrollTo().performTextReplacement("Утренний заказ")
            compose.onNodeWithText("Имя клиента").performScrollTo()
            compose.onNodeWithText("13 февраля 1991").assertIsDisplayed()
            capture("crm", wholeScreen = true)
            compose.onNodeWithText("Добавить контакт").performScrollTo().performClick()
            compose.onNodeWithText("Тип контакта").performScrollTo().performTouchInput { click() }
            compose.onNodeWithText("Email").performClick()
            compose.onNodeWithText("Значение").performScrollTo().performTextReplacement("anna@example.com")
            compose.runOnIdle {
                val state = vm.state.value
                assertEquals("Анна", state.name)
                assertEquals(true, state.isVip)
                assertEquals("1991-02-13", state.birthDate)
                assertEquals("Утренний заказ", state.note)
                assertEquals(CrmContactType.EMAIL, state.contacts.single().type)
                assertEquals("anna@example.com", state.contacts.single().value)
            }
        } finally {
            vm.viewModelScope.cancel()
            db.close()
        }
    }

    @Test
    fun computedPortionsKeepLongValuesAndDoNotOfferAKeyboard() {
        var edits = 0
        form {
            FermaFieldPair(
                modifier = Modifier.widthIn(max = 304.dp),
                first = { PortionValue("За одну выдачу", "12 345 678,125 кг", it) },
                second = { PortionValue("В день кормления", "24 691 356,25 кг", it) { edits++ } }
            )
        }
        capture("portions")
        for (amount in listOf("12 345 678,125 кг", "24 691 356,25 кг")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(amount, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("Обрезано значение $amount", layouts.single().hasVisualOverflow)
        }
        compose.onNodeWithText("24 691 356,25 кг").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, edits) }
    }

    @Test
    fun firstProjectHasEditableFieldsEvenWithoutSavedSuggestions() {
        var breed by mutableStateOf("Холмогорская")
        var buyer by mutableStateOf("")
        form {
            OutlinedTextAnimalBreedNew(breed, { breed = it }, emptyList(), isAnimalGroup = false)
            OutlinedTextBuyerNew(buyer, { buyer = it }, emptyList())
            OutlinedTextCategoryNew("Молочная продукция", {}, listOf("Молочная продукция", "Мясо"))
        }
        capture("first-project")
        compose.onNodeWithText("Введите имя покупателя").assertIsDisplayed()
        compose.onNodeWithText("Холмогорская").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("Холмогорская")).performTextReplacement("Ярославская")
        compose.onNode(hasSetTextAction() and hasText("Покупатель")).performTextReplacement("Анна")
        compose.runOnIdle {
            assertEquals("Ярославская", breed)
            assertEquals("Анна", buyer)
        }
    }

    @Test
    fun pickerAndEditableListAcceptTouchAndKeepDisabledFieldsDisabled() {
        var buyer by mutableStateOf("")
        var quantity by mutableStateOf("1,5")
        var unit by mutableStateOf(Suffix.LITERS)
        form {
            OutlinedTextBuyerNew(buyer, { buyer = it }, listOf("Анна", "Борис"))
            OutlinedTextCountNew(
                value = quantity, onValueChange = { quantity = it }, suffix = unit,
                onSuffixChange = { unit = it }, suffixList = listOf(Suffix.LITERS, Suffix.KILOGRAM),
                isError = false
            )
            OutlinedTextDateNew("19.12.2026", {}, enable = false)
        }
        compose.onNodeWithText("19 декабря 2026").assertIsNotEnabled()
        compose.onNodeWithText("Выберите покупателя").performTouchInput { click() }
        compose.onNodeWithText("Борис").performClick()
        compose.runOnIdle { assertEquals("Борис", buyer) }
        compose.onNodeWithText("Единица").performTouchInput { click() }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.suffix_kilogram)).performClick()
        compose.runOnIdle {
            assertEquals(Suffix.KILOGRAM, unit)
            assertEquals("1,5", quantity)
        }
        compose.onNodeWithText("Борис").performTouchInput { click() }
        compose.onNodeWithContentDescription("Очистить поле").performClick()
        compose.runOnIdle { assertEquals("", buyer) }
    }
}

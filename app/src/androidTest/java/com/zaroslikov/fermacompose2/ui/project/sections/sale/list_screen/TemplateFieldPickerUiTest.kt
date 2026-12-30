package com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.dto.animal.AnimalForAddDomain
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.supportFun.toResId
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddEntryBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddErrors
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddListReduce
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddListState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddPickList
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddProduct
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddProductState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.AddUiState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.EnterInPatternBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateFieldsState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateState
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesEnterInPatternBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesEntryBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesListReduce
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesListState
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesProduct
import com.zaroslikov.fermacompose2.ui.project.sections.expenses.list_screen.ExpensesProductState
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffEnterInPatternBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffEntryBottomSheet
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListReduce
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListState
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffProduct
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffProductState
import com.zaroslikov.fermacompose2.utils.ResourceProviderImpl
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class TemplateFieldPickerUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resources = ResourceProviderImpl(context)
    private val sale = SaleProduct(title = "Яйцо", count = "10", price = "120", buyer = "Ирина")
    private val template = TemplateState(name = "Продажа яиц", isTemplate = true)

    private fun option(label: String) = compose.onNode(isToggleable() and hasText(label))
    private fun input(label: String) = compose.onNode(hasSetTextAction() and hasText(label))
    private fun field(label: String) = compose.onNode(hasText(label) and !isToggleable())
    private fun unitField() = field("Единица")

    private fun capture(fileName: String) {
        if (InstrumentationRegistry.getArguments().getString("templateScreens") != "true") return
        val screen = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(context.filesDir, fileName).outputStream().use {
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun openSaleEditor(initial: SaleProductState) {
        val reducer = SaleListReduce(resources)
        var state by mutableStateOf(SaleListState(currentProduct = initial))
        compose.setContent {
            FermaCompose2Theme {
                SaleEntryBottomSheet(
                    state.ui.colors, state.currentProduct,
                    onIntent = { state = reducer.reducer(state, it) },
                    onTemplateIntent = {}
                )
            }
        }
    }

    @Test fun selectingFieldsHidesFixedInputsAndDeselectingRestoresValues() {
        openSaleEditor(SaleProductState(product = sale, template = template))
        compose.onNodeWithText("Спрашивать при продаже").assertExists()
        compose.onNodeWithText("0 из 8").assertExists()
        option("Количество").assertIsOff().performClick()
        option("Покупатель").assertIsOff().performClick()
        compose.onNodeWithText("2 из 8").assertExists()
        compose.onNodeWithText("Из шаблона").assertExists()
        input("Количество*").assertDoesNotExist()
        input("Покупатель").assertDoesNotExist()
        unitField().assertExists()
        capture("sale-template.png")

        option("Единица").performClick()
        unitField().assertDoesNotExist()
        option("Количество").assertIsOn().performClick()
        input("Количество*").assert(hasText("10"))
        unitField().assertDoesNotExist()
        option("Покупатель").assertIsOn().performClick()
        input("Покупатель").assert(hasText("Ирина"))
        compose.onNodeWithText("1 из 8").assertExists()
    }

    @Test fun editingTemplateCanDeferEveryFieldThenRestoreFixedPrice() {
        openSaleEditor(SaleProductState(
            product = sale.copy(isEntry = false, count = "", buyer = ""),
            template = template.copy(activeField = TemplateFieldsState(
                isCount = true, isBuyer = true, isNote = true, isDate = true
            ))
        ))
        compose.onNodeWithText("4 из 8").assertExists()
        listOf("Количество", "Покупатель", "Примечание", "Дата").forEach { option(it).assertIsOn() }
        listOf("Товар", "Единица", "Стоимость", "Категория").forEach {
            option(it).assertIsOff().performClick()
        }
        compose.onNodeWithText("8 из 8").assertExists()
        compose.onNodeWithText("Из шаблона").assertDoesNotExist()
        listOf("Товар*", "Количество*", "Категория", "Покупатель", "Примечание").forEach {
            input(it).assertDoesNotExist()
        }
        unitField().assertDoesNotExist()
        compose.onNodeWithContentDescription("Сумма продажи").assertDoesNotExist()

        option("Дата").performClick()
        compose.onNodeWithText("7 из 8").assertExists()
        compose.onNodeWithText("Из шаблона").assertDoesNotExist()
        option("Стоимость").assertIsOn().performClick()
        compose.onNodeWithText("6 из 8").assertExists()
        compose.onNodeWithText("Из шаблона").assertExists()
        compose.onNodeWithContentDescription("Сумма продажи").assert(hasText("120"))
    }

    @Test fun applicationAsksForSelectedFieldsIncludingDateAndNoteButKeepsUnitFixed() {
        val state = SaleProductState(
            product = sale.copy(count = "", buyer = ""),
            template = template.copy(
                isTemplate = false, isTemplateEntry = true,
                activeField = TemplateFieldsState(isCount = true, isBuyer = true, isDate = true, isNote = true)
            )
        )
        compose.setContent {
            FermaCompose2Theme {
                SaleEnterInPatternBottomSheet(
                    colors = SaleUiState().colors, state = state, onDismissRequest = {},
                    onIntent = {}, onInsertAndScannerAgain = {}, onInsertClick = {}
                )
            }
        }
        input("Количество*").assertExists()
        input("Покупатель").assertExists()
        input("Примечание").assertExists()
        field("Дата").assertHasClickAction()
        unitField().assertDoesNotExist()
        compose.onNodeWithText("Спрашивать при продаже").assertDoesNotExist()
    }

    @Test fun purchaseApplicationCanChangeOnlyUnitWithFixedQuantity() {
        val reducer = ExpensesListReduce(resources)
        var state by mutableStateOf(ExpensesListState(currentProduct = ExpensesProductState(
            product = ExpensesProduct(title = "Сено", count = "4", price = "600", countSuffix = Suffix.NO),
            template = TemplateState(name = "Покупка сена", isTemplateEntry = true,
                activeField = TemplateFieldsState(isSuffix = true))
        )))
        compose.setContent {
            FermaCompose2Theme {
                ExpensesEnterInPatternBottomSheet(
                    colors = state.ui.colors, state = state.currentProduct, onDismissRequest = {},
                    onIntent = { state = reducer.reducer(state, it) }, onInsertAndScannerAgain = {}, onInsertClick = {}
                )
            }
        }
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        val kg = context.getString(Suffix.KILOGRAM.toResId())
        val unit = compose.onNode(hasClickAction() and hasText("Единица"))
        unit.performScrollTo().performClick()
        compose.onNode(hasClickAction() and hasText(kg)).performClick()
        unit.assert(hasText(kg))
        compose.runOnIdle {
            assertTrue(state.currentProduct.product.countSuffix == Suffix.KILOGRAM)
            assertTrue(state.currentProduct.product.count == "4")
        }
    }

    @Test fun fixedProductionTemplateCanBeAppliedWithoutAnyInput() {
        val state = AddProductState(
            product = AddProduct(title = "Яйцо", count = "10"),
            template = TemplateState(name = "Сбор продукции", isTemplateEntry = true),
            errors = AddErrors(hasAnyError = true)
        )
        var inserted = false
        compose.setContent {
            FermaCompose2Theme {
                EnterInPatternBottomSheet(
                    colors = AddUiState().colors, state = state, onDismissRequest = {},
                    onIntent = {}, onInsertAndScannerAgain = {}, onInsertClick = { inserted = true }
                )
            }
        }
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        listOf("Единица", "Животное", "Дата").forEach {
            compose.onNode(hasClickAction() and hasText(it)).assertDoesNotExist()
        }
        val add = context.getString(com.zaroslikov.desing.R.string.button_add)
        compose.onNode(hasClickAction() and hasText(add)).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(inserted) }
    }

    @Test fun writeOffApplicationCanChangeOnlyType() {
        val reducer = WriteOffListReduce(resources)
        var state by mutableStateOf(WriteOffListState(currentProduct = WriteOffProductState(
            product = WriteOffProduct(title = "Яйцо", count = "3", price = "30", status = false),
            template = TemplateState(name = "Списание яиц", isTemplateEntry = true,
                activeField = TemplateFieldsState(isWriteOffStatus = true))
        )))
        compose.setContent {
            FermaCompose2Theme {
                WriteOffEnterInPatternBottomSheet(
                    colors = state.ui.colors, state = state.currentProduct, onDismissRequest = {},
                    onIntent = { state = reducer.reducer(state, it) }, onInsertAndScannerAgain = {}, onInsertClick = {}
                )
            }
        }
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        val type = compose.onNode(hasClickAction() and hasText("Тип списания"))
        type.performScrollTo().performClick()
        compose.onNode(hasClickAction() and hasText("На собственные нужды")).performClick()
        type.assert(hasText("На собственные нужды"))
        compose.runOnIdle { assertTrue(state.currentProduct.product.status) }
    }

    @Test fun ordinarySaleKeepsItsInputsWithoutTemplateOptions() {
        openSaleEditor(SaleProductState(product = sale))
        compose.onNodeWithText("Спрашивать при продаже").assertDoesNotExist()
        compose.onNodeWithText("Из шаблона").assertDoesNotExist()
        option("Многопроектный шаблон").assertDoesNotExist()
        option("Дата").assertDoesNotExist()
        option("Примечание").assertDoesNotExist()
        input("Количество*").assert(hasText("10"))
        input("Покупатель").assert(hasText("Ирина"))
        unitField().assertExists()
    }

    @Test fun purchaseKeepsQuantityAndUnitIndependentAndRestoresPrice() {
        val reducer = ExpensesListReduce(resources)
        var state by mutableStateOf(ExpensesListState(currentProduct = ExpensesProductState(
            product = ExpensesProduct(title = "Сено", count = "4", price = "600"),
            template = template.copy(name = "Покупка сена")
        )))
        compose.setContent {
            FermaCompose2Theme {
                ExpensesEntryBottomSheet(
                    state.ui.colors, state.currentProduct,
                    onIntent = { state = reducer.reducer(state, it) }, onTemplateIntent = {}
                )
            }
        }
        compose.onNodeWithText("Спрашивать при покупке").assertExists()
        option("Единица").performClick()
        unitField().assertDoesNotExist()
        input("Количество*").assert(hasText("4"))
        option("Количество").performClick()
        option("Единица").performClick()
        input("Количество*").assertDoesNotExist()
        unitField().assertExists()
        option("Стоимость").performClick()
        compose.onNodeWithContentDescription("Сумма покупки").assertDoesNotExist()
        compose.onNodeWithText("2 из 7").assertExists()
        capture("expenses-template.png")
        option("Стоимость").performClick()
        compose.onNodeWithContentDescription("Сумма покупки").assert(hasText("600"))
    }

    private fun openProductionEditor(animals: List<AnimalForAddDomain>) {
        val reducer = AddListReduce(resources)
        var state by mutableStateOf(AddListState(currentProduct = AddProductState(
            product = AddProduct(title = "Молоко", count = "5", note = "Вечерний удой"),
            pickList = AddPickList(animals = animals),
            template = template.copy(name = "Удой")
        )))
        compose.setContent {
            FermaCompose2Theme {
                AddEntryBottomSheet(
                    state.currentProduct, state.ui.colors,
                    onIntent = { state = reducer.reducer(state, it) }, onTemplateIntent = {}
                )
            }
        }
    }

    @Test fun productionWithoutAnimalsOmitsAnimalAndKeepsProjectScopeOutOfCounter() {
        openProductionEditor(emptyList())
        option("Животное").assertDoesNotExist()
        option("Стоимость").assertDoesNotExist()
        option("Многопроектный шаблон").assertIsOff().performClick()
        option("Многопроектный шаблон").assertIsOn()
        compose.onNodeWithText("0 из 6").assertExists()
    }

    @Test fun multiProjectProductionRequiresChoosingAnimalWhenApplying() {
        openProductionEditor(listOf(AnimalForAddDomain(1L, "Зорька", "Корова")))
        compose.onNodeWithText("Спрашивать при добавлении").assertExists()
        field("Животное").assertExists()
        option("Дата").performClick()
        option("Примечание").performClick()
        input("Примечание").assertDoesNotExist()
        option("Многопроектный шаблон").performClick()
        option("Животное").assertIsOn().assertIsNotEnabled()
        field("Животное").assertDoesNotExist()
        compose.onNodeWithText("3 из 7").assertExists()
        capture("add-template.png")
        option("Многопроектный шаблон").performClick()
        option("Животное").assertIsEnabled()
        option("Примечание").performClick()
        input("Примечание").assert(hasText("Вечерний удой"))
    }

    @Test fun writeOffDefersTypeAndPriceAndLocksProductAndUnitForMultipleProjects() {
        val reducer = WriteOffListReduce(resources)
        var state by mutableStateOf(WriteOffListState(currentProduct = WriteOffProductState(
            product = WriteOffProduct(title = "Яйцо", count = "3", price = "30", status = true),
            template = template.copy(name = "Списание яиц")
        )))
        compose.setContent {
            FermaCompose2Theme {
                WriteOffEntryBottomSheet(
                    state.ui.colors, state.currentProduct,
                    onIntent = { state = reducer.reducer(state, it) }, onTemplateIntent = {}
                )
            }
        }
        compose.onNodeWithText("Спрашивать при списании").assertExists()
        field("Тип списания").assert(hasText("На собственные нужды"))
        option("Тип списания").performClick()
        option("Стоимость").performClick()
        field("Тип списания").assertDoesNotExist()
        compose.onNodeWithContentDescription("Сумма списания").assertDoesNotExist()
        option("Многопроектный шаблон").performClick()
        option("Товар").assertIsOn().assertIsNotEnabled()
        option("Единица").assertIsOn().assertIsNotEnabled()
        unitField().assertDoesNotExist()
        compose.onNodeWithText("4 из 8").assertExists()
        capture("write-off-template.png")
        option("Многопроектный шаблон").performClick()
        option("Товар").assertIsEnabled()
        option("Единица").assertIsEnabled()
        option("Тип списания").performClick()
        field("Тип списания").assert(hasText("На собственные нужды"))
        option("Стоимость").performClick()
        compose.onNodeWithContentDescription("Сумма списания").assert(hasText("30"))
    }
}

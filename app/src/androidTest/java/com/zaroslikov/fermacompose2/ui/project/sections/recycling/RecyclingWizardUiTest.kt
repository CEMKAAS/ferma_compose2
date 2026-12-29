package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.fermacompose2.ui.theme.FermaCompose2Theme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class RecyclingWizardUiTest {
    @get:Rule val compose = createComposeRule()

    private val stock = listOf(
        ProcessingStock("Молоко", Suffix.LITERS, ProductOrigin.ADD, 18.0, 60.0),
        ProcessingStock("Сливки", Suffix.LITERS, ProductOrigin.ADD, 2.0, null),
        ProcessingStock("Закваска", Suffix.PIECES, ProductOrigin.EXPENSES, 4.0, 55.0,
            listOf(ProcessingLot(20261203, 1, 4.0, 220.0))),
        ProcessingStock("Сахар", Suffix.KILOGRAM, ProductOrigin.EXPENSES, 8.0, null,
            listOf(ProcessingLot(20261209, 3, 5.0, null), ProcessingLot(20261120, 2, 3.0, 216.0)))
    )

    private data class Saved(
        val start: LocalDateTime, val raw: List<DomainWriteOffTable>,
        val products: List<DomainRecyclingProduct>, val note: String
    )

    private val saved = mutableListOf<Saved>()

    private fun open() {
        compose.setContent {
            FermaCompose2Theme {
                Box(Modifier.safeDrawingPadding()) {
                    RecyclingWizard(stock, listOf("Сыр", "Сыворотка"), Suffix.RUBLE, false,
                        { fail("Unexpected dismissal") }) { start, raw, products, note ->
                        saved.add(Saved(start, raw, products, note))
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("recyclingScreens") != "true") return
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "screens")
        directory.mkdirs()
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).reveal().assertIsEnabled().assertIsDisplayed().performClick()
    private fun enter(label: String, value: String, index: Int = 0) =
        compose.onAllNodesWithContentDescription(label)[index].performScrollTo().performTextReplacement(value)

    private fun tapStockRow(text: String) {
        compose.revealStockRow(text)
        tap(text)
    }

    @Test fun purchasesShowTheirLatestDateEvenWithoutAPrice() {
        open()
        compose.revealStockRow("Закваска")
        compose.onNode(hasText("Закваска") and hasText("03.12.2026", substring = true)
            and hasText("55 ₽/шт")).assertIsDisplayed()
        compose.revealStockRow("Сахар")
        compose.onNode(hasText("Сахар") and hasText("Последняя покупка", substring = true)
            and hasText("09.12.2026", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("20.11.2026", substring = true).assertDoesNotExist()
        capture("wizard-01-purchase-dates")
    }

    @Test fun stockSectionsCollapseIndependentlyAndKeepSelectionAfterBack() {
        open()
        tapStockRow("Молоко")
        tapStockRow("Своя продукция")
        compose.onNodeWithText("Молоко").assertDoesNotExist()
        tapStockRow("Закваска")
        capture("wizard-01-purchases")
        tapStockRow("Покупки")
        compose.onNodeWithText("Закваска").assertDoesNotExist()
        capture("wizard-01-collapsed")
        tap("Далее")
        compose.onNodeWithContentDescription("Количество сырья · Молоко").assertExists()
        compose.onNodeWithContentDescription("Количество сырья · Закваска").assertExists()
        tap("Назад")
        compose.revealStockRow("Покупки")
        compose.onNodeWithText("Закваска").assertDoesNotExist()
        tapStockRow("Своя продукция")
        compose.revealStockRow("Молоко")
        compose.onNodeWithText("Молоко").assertIsOn()
        tapStockRow("Покупки")
        compose.revealStockRow("Закваска")
        compose.onNodeWithText("Закваска").assertIsOn()
    }

    @Test fun ownAndPurchasedIngredientsAppearTogetherInCostsAndReview() {
        open()
        tapStockRow("Молоко")
        tapStockRow("Закваска")
        tap("Далее")
        enter("Количество сырья · Молоко", "1")
        enter("Количество сырья · Закваска", "1")
        tap("Далее")
        enter("Название", "Йогурт")
        tap("Будет готово позже")
        enter("Часы", "2")
        enter("Минуты", "00")
        tap("Далее")
        compose.onNodeWithText("115 ₽").reveal().assertIsDisplayed()
        compose.onNodeWithText("Молоко").reveal().assertIsDisplayed()
        compose.onNodeWithText("60 ₽").assertExists()
        compose.onNodeWithText("Закваска").reveal().assertIsDisplayed()
        compose.onNodeWithText("55 ₽").assertExists()
        capture("wizard-04-ingredients")
        tap("Далее")
        compose.onNodeWithText("Спишется со склада").assertExists()
        compose.onNodeWithText("Молоко").reveal().assertIsDisplayed()
        compose.onNodeWithText("Закваска").reveal().assertIsDisplayed()
        capture("wizard-05-ingredients")
    }

    @Test fun searchTemporarilyRevealsCollapsedStock() {
        open()
        tapStockRow("Своя продукция")
        tapStockRow("Покупки")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithContentDescription("Поиск по остаткам").reveal().performTextReplacement("Закв")
        compose.revealStockRow("Закваска")
        compose.onNodeWithText("Закваска").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithContentDescription("Очистить поиск").reveal().performClick()
        compose.revealStockRow("Покупки")
        compose.onNodeWithText("Закваска").assertDoesNotExist()
        compose.onNodeWithText("Молоко").assertDoesNotExist()
    }

    @Test fun plannedOutputWithoutWeightCanBeSaved() {
        open()
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        capture("wizard-01")
        compose.revealStockRow("Молоко")
        tap("Молоко")
        compose.onNodeWithText("Выбран 1 продукт").assertExists()
        capture("wizard-01-selected")
        tap("Далее")
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        enter("Количество сырья · Молоко", "6")
        capture("wizard-02")
        tap("Далее")
        enter("Название", "Творог")
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        tap("Будет готово позже")
        enter("Часы", "8")
        enter("Минуты", "00")
        capture("wizard-03")
        tap("Далее")
        compose.onNodeWithText("Стоимость сырья").assertExists()
        capture("wizard-04")
        tap("Далее")
        compose.onNodeWithText("Планируемый выход").assertExists()
        capture("wizard-05")
        enter("Примечание", "К вечерней дойке")
        tap("Сохранить")
        compose.runOnIdle {
            val result = saved.single()
            assertEquals("К вечерней дойке", result.note)
            assertEquals(360.0, result.raw.single().priceAll!!, 0.0)
            val curd = result.products.single()
            assertEquals("Творог", curd.title)
            assertEquals(0.0, curd.count, 0.0)
            assertEquals(Suffix.NO, curd.countSuffix)
            assertTrue(curd.manualReceipt)
            assertEquals(result.start.plusHours(8), curd.readyDateTime())
        }
    }

    @Test fun twoImmediateOutputsUseSeparateQuantitiesAndRecoverAfterBack() {
        open()
        compose.revealStockRow("Молоко")
        tap("Молоко")
        tap("Далее")
        enter("Количество сырья · Молоко", "19")
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        compose.onNodeWithText("Недостаточно сырья на складе").assertExists()
        enter("Количество сырья · Молоко", "6")
        tap("Далее")
        enter("Название", "Творог")
        enter("Количество", "1,2")
        tap("Выбрать")
        tap("Килограммы")
        compose.onNodeWithText("Добавить продукт", substring = true).performScrollTo().performClick()
        enter("Название", "Сыворотка", 1)
        enter("Количество", "4,5", 1)
        compose.onNodeWithText("Выбрать").performScrollTo().performClick()
        tap("Литры")
        tap("Назад")
        enter("Количество сырья · Молоко", "7")
        tap("Далее")
        tap("Далее")
        compose.onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement("200")
        compose.onNodeWithText("На 180 ₽ ниже затрат").assertExists()
        compose.onAllNodes(hasSetTextAction())[2].performScrollTo().performTextReplacement("30")
        compose.onNodeWithText("На 45 ₽ ниже затрат").performScrollTo().assertIsDisplayed()
        capture("wizard-04-priced")
        tap("Далее")
        compose.onNodeWithText("Поступит на склад").assertExists()
        capture("wizard-05-products")
        tap("Сохранить")
        compose.runOnIdle {
            val result = saved.single()
            assertEquals(7.0, result.raw.single().count, 0.0)
            assertEquals(listOf("Творог", "Сыворотка"), result.products.map { it.title })
            assertEquals(listOf(1.2, 4.5), result.products.map { it.count })
            assertEquals(listOf(Suffix.KILOGRAM, Suffix.LITERS), result.products.map { it.countSuffix })
            assertEquals(listOf(200.0, 30.0), result.products.map { it.unitPrice })
            assertTrue(result.products.none { it.manualReceipt })
        }
    }
}

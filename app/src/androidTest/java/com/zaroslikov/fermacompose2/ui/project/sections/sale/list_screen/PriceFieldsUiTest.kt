package com.zaroslikov.fermacompose2.ui.project.sections.sale.list_screen

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.fermacompose2.ui.elements.TextField.PriceFields
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateFieldsState
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.TemplateState
import com.zaroslikov.fermacompose2.utils.ResourceProviderImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class PriceFieldsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val auto = SemanticsMatcher.expectValue(
        SemanticsProperties.StateDescription, "Рассчитано автоматически"
    )

    private fun field(label: String) = compose.onNodeWithContentDescription(label)

    private fun assertPrice(label: String, expected: String, calculated: Boolean) {
        val node = field(label)
        node.assert(hasText(expected))
        if (calculated) node.assert(auto) else node.assert(!auto)
        val bitmap = node.captureToImage().asAndroidBitmap()
        val background = bitmap.getPixel(bitmap.width / 2, bitmap.height / 12)
        assertEquals(calculated, background == Color(0xFFE5F7F1).toArgb())
    }

    private fun capture(fileName: String) {
        if (InstrumentationRegistry.getArguments().getString("priceScreens") != "true") return
        val screen = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(context.filesDir, fileName).outputStream().use {
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun saleMovesHighlightOnlyOnEditAndRecalculatesOnQuantityChange() {
        val reducer = SaleListReduce(ResourceProviderImpl(context))
        var state by mutableStateOf(SaleListState(
            currentProduct = SaleProductState(product = SaleProduct(title = "Яйца", count = "3"))
        ))
        compose.setContent {
            FermaCompose2Theme {
                SaleEntryBottomSheet(
                    state.ui.colors, state.currentProduct,
                    onIntent = { state = reducer.reducer(state, it) },
                    onTemplateIntent = {}
                )
            }
        }
        val total = "Сумма продажи"
        val unit = "Цена за 1 шт."
        field(total).performScrollTo().performTextReplacement("100")
        compose.waitForIdle()
        val unitBounds = field(unit).fetchSemanticsNode().boundsInRoot
        val totalBounds = field(total).fetchSemanticsNode().boundsInRoot
        assertTrue(unitBounds.right < totalBounds.left || unitBounds.bottom < totalBounds.top)
        assertPrice(total, "100", false)
        assertPrice(unit, "33,33", true)
        capture("sale-total.png")
        field(unit).performClick()
        compose.runOnIdle { assertEquals("100", state.currentProduct.product.price) }
        field(unit).assert(auto).performTextReplacement("12,5")
        assertPrice(unit, "12,5", false)
        assertPrice(total, "37,5", true)
        capture("sale-unit.png")
        compose.onNode(hasSetTextAction() and hasText("Количество*")).performTextReplacement("4")
        field(total).performScrollTo().assert(hasText("50")).assert(auto)
        field(total).performTextReplacement("28")
        field(unit).assert(hasText("7")).assert(auto)
        field(total).performTextClearance()
        compose.onAllNodes(auto).assertCountEquals(0)
        compose.runOnIdle { assertTrue(state.currentProduct.product.price.isBlank()) }
    }

    @Test fun narrowPurchaseWaitsForQuantityAndKeepsDecimalInput() {
        var state by mutableStateOf(SaleProduct(countSuffix = Suffix.KILOGRAM))
        compose.setContent {
            FermaCompose2Theme {
                Column(Modifier.safeDrawingPadding().width(248.dp)) {
                    PriceFields(
                        price = state.price, priceAll = state.priceAll, isAutoPrice = state.isAutoPrice,
                        count = state.count, countSuffix = state.countSuffix, priceSuffix = Suffix.RUBLE,
                        totalLabelRes = com.zaroslikov.fermacompose2.R.string.purchase_amount,
                        onPriceChange = { value, perUnit -> state = state.copy(price = value, isAutoPrice = perUnit) }
                    )
                }
            }
        }
        val total = field("Сумма покупки")
        val unit = field("Цена за 1 кг.")
        assertTrue(unit.fetchSemanticsNode().boundsInRoot.bottom < total.fetchSemanticsNode().boundsInRoot.top)
        total.performTextReplacement("10.50")
        compose.onAllNodes(auto).assertCountEquals(0)
        compose.runOnIdle { state = state.copy(count = "0") }
        compose.onAllNodes(auto).assertCountEquals(0)
        compose.runOnIdle { state = state.copy(count = "1,5") }
        unit.assert(hasText("7")).assert(auto)
        total.assert(hasText("10.50"))
        total.performTextReplacement("1,2.3")
        total.assert(hasText("10.50"))
    }

    @Test fun fixedTemplateRateRecalculatesWithoutMakingTheRateEditable() {
        val reducer = SaleListReduce(ResourceProviderImpl(context))
        var state by mutableStateOf(SaleListState(
            currentProduct = SaleProductState(
                product = SaleProduct(title = "Яйца", price = "12", isAutoPrice = true, priceAll = "0"),
                template = TemplateState(name = "Яйца по 12", isTemplateEntry = true,
                    activeField = TemplateFieldsState(isCount = true))
            )
        ))
        compose.setContent {
            FermaCompose2Theme {
                SaleEnterInPatternBottomSheet(
                    colors = state.ui.colors,
                    state = state.currentProduct,
                    onDismissRequest = {},
                    onIntent = { state = reducer.reducer(state, it) },
                    onInsertAndScannerAgain = {},
                    onInsertClick = {}
                )
            }
        }
        field("Цена за 1 шт.").assert(hasText("12")).assert(!hasSetTextAction())
        compose.onAllNodes(auto).assertCountEquals(0)
        compose.onNode(hasSetTextAction() and hasText("Количество*")).performTextReplacement("5")
        field("Сумма продажи").assert(auto).assert(hasText("60")).assert(!hasSetTextAction())
    }
}

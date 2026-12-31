package com.zaroslikov.fermacompose2.ui.elements

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.TemplateType
import com.zaroslikov.domain.models.table.template.DomainTemplateTable
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.supportFun.DomainChartPoint
import com.zaroslikov.fermacompose2.ui.elements.bottomSheet.FullQrCodeCard
import com.zaroslikov.fermacompose2.ui.elements.сompositions.CustomLineChart
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisContainer
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisEnum
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisState
import com.zaroslikov.fermacompose2.ui.start.settings.ImportWarning
import com.zaroslikov.fermacompose2.utils.QrGeneratorImpl
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppCardsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun projectPhotoKeepsItsOriginalPixelsWhenThemeChanges() {
        val file = File.createTempFile("photo", ".png", context.cacheDir)
        val left = Color(0xFFB32D44).toArgb()
        val right = Color(0xFF237EB3).toArgb()
        val dark = mutableStateOf(false)
        try {
            val colors = IntArray(128 * 128) { if (it % 128 < 64) left else right }
            val bitmap = Bitmap.createBitmap(colors, 128, 128, Bitmap.Config.ARGB_8888)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            compose.setContent {
                FermaCompose2Theme(darkTheme = dark.value) {
                    ProjectIcon(
                        modifier = Modifier.testTag("photo"),
                        imagePath = file.path,
                        currentIcon = AppIcon.EGG,
                        color = Color.White
                    )
                }
            }
            fun photoColors(): List<Int> {
                val image = compose.onNodeWithTag("photo").captureToImage()
                val pixels = IntArray(image.width * image.height)
                image.readPixels(pixels)
                val row = (image.height / 2) * image.width
                return listOf(pixels[row + image.width / 4], pixels[row + 3 * image.width / 4])
            }
            // Ждём фактической загрузки файла в Coil.
            compose.waitUntil(10_000) { photoColors() == listOf(left, right) }
            compose.runOnIdle { dark.value = true }
            assertEquals(listOf(left, right), photoColors())
        } finally {
            file.delete()
        }
    }

    @Test
    fun exportedQrCardKeepsWhitePaperDarkLabelsAndReadableCodeInBothThemes() {
        val dark = mutableStateOf(false)
        val payload = "myferma://template/test"
        val bitmap = QrGeneratorImpl(context).generate(payload)
        val template = DomainTemplateTable(
            templateType = TemplateType.ADD, nameTemplate = "Утро", title = "Молоко",
            count = null, countSuffix = null, price = null, priceSuffix = null,
            isDate = false, category = null, note = null, isPinned = false,
            isMultiProjectTemplate = false, idPT = 1L
        )
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark.value) {
                FullQrCodeCard(Modifier.testTag("qr"), bitmap, template)
            }
        }
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            val image = compose.onNodeWithTag("qr").captureToImage()
            capture(if (night) "qr-dark" else "qr-light", compose.onNodeWithTag("qr"))
            val pixels = IntArray(image.width * image.height)
            image.readPixels(pixels)
            // Слева от кода, внутри отступа экспортируемой карточки.
            assertEquals(Color.White.toArgb(), pixels[image.width * (image.height / 2) + image.width / 32])
            val source = RGBLuminanceSource(image.width, image.height, pixels)
            assertEquals(payload, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("Молоко", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(Color(0xFF101828), layouts.single().layoutInput.style.color)
        }
    }

    @Test
    fun productionSummaryKeepsStockPriceAndBoardAction() {
        var opens = 0
        val points = listOf(8f, 12f, 10f, 16f, 11f, 14f, 13f).mapIndexed { i, value ->
            DomainChartPoint((i + 1).toString(), value)
        }
        val selected = mutableStateOf(FinanceAnalysisEnum.STOCK)
        compose.setContent {
            FermaCompose2Theme {
                FinanceAnalysisContainer(
                    modifier = Modifier.fillMaxWidth().background(fermaColors.background)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                    state = FinanceAnalysisState(
                        countProduct = 84.0, stock = 12.0, averagePrice = 65.0,
                        totalPrice = 5460.0, realizedPrice = 4680.0, potentialBalance = 780.0,
                        charFilter = listOf(points to FinanceAnalysisEnum.STOCK),
                        charSelection = selected.value
                    ),
                    onTraceBoardClick = { opens++ },
                    onCharSelectionClick = { selected.value = it }
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.analysis_screen_total_produced)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.analysis_screen_in_stock)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.analysis_screen_average_price)).assertIsDisplayed()
        capture("finance", compose.onRoot())
        compose.onNodeWithText(context.getString(R.string.trace_board_button)).performClick()
        compose.runOnIdle { assertEquals(1, opens) }
        // Прокручиваем весь экран, а не только горизонтальный ряд вариантов графика.
        val count = compose.onNodeWithText("0 " + context.getString(R.string.analysis_screen_entries))
        val layouts = mutableListOf<TextLayoutResult>()
        count.performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        compose.onNodeWithText(context.getString(R.string.analysis_screen_char_produced))
            .performScrollTo().assertIsDisplayed()
        capture("finance-chart", compose.onRoot())
        compose.onNodeWithText(context.getString(R.string.analysis_screen_sold)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.analysis_screen_char_sale))
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun chartKeepsSelectedPointWhenThemeChangesAndAcceptsEmptyData() {
        val dark = mutableStateOf(false)
        val values = mutableStateOf(listOf(1f, 2f, 1f))
        compose.setContent {
            FermaCompose2Theme(darkTheme = dark.value) {
                CustomLineChart(
                    modifier = Modifier.fillMaxWidth().background(fermaColors.card).testTag("chart"),
                    values = values.value,
                    labels = values.value.indices.map { it.toString() },
                    lineColor = fermaColors.accent,
                    pointColor = fermaColors.accent,
                    suffix = "л"
                )
            }
        }
        val chart = compose.onNodeWithTag("chart")
        val left = with(compose.density) { 36.dp.toPx() }
        chart.performTouchInput { click(center.copy(x = left)) }
        compose.runOnIdle { dark.value = true }
        val image = chart.captureToImage()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        // На тёмной карточке должны остаться и линия, и открытая подсказка.
        assertTrue(pixels.count { it == Color(0xFF5EE9B5).toArgb() } > 100)
        assertTrue(pixels.count { it == Color(0xFF303030).toArgb() } > 100)
        compose.runOnIdle { values.value = emptyList() }
        chart.performTouchInput { click(center) }
        chart.assertIsDisplayed()
    }

    @Test
    fun importWarningShowsFullExplanationAndCanBeCancelled() {
        var dismissals = 0
        compose.setContent {
            FermaCompose2Theme {
                ImportWarning(onDismissRequest = { dismissals++ }, onImportDatabase = { error("Импорт не запрашивали") })
            }
        }
        compose.onNodeWithText(context.getString(R.string.settings_screen_import_data_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_screen_import_data_text)).assertIsDisplayed()
        capture("import", compose.onNode(isDialog()))
        compose.onNodeWithText(context.getString(R.string.button_text_cancel)).performClick()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    private fun capture(name: String, node: SemanticsNodeInteraction) {
        if (InstrumentationRegistry.getArguments().getString("cardScreens") != "true") return
        val image = node.captureToImage().asAndroidBitmap()
        context.filesDir.resolve("$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}

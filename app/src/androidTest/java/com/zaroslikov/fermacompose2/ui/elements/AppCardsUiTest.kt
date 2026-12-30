package com.zaroslikov.fermacompose2.ui.elements

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisContainer
import com.zaroslikov.fermacompose2.ui.project.finance.analysis.FinanceAnalysisState
import com.zaroslikov.fermacompose2.ui.start.settings.ImportWarning
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AppCardsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun productionSummaryKeepsStockPriceAndBoardAction() {
        var opens = 0
        compose.setContent {
            FermaCompose2Theme {
                FinanceAnalysisContainer(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    state = FinanceAnalysisState(
                        countProduct = 84.0, stock = 12.0, averagePrice = 65.0,
                        totalPrice = 5460.0, realizedPrice = 4680.0, potentialBalance = 780.0
                    ),
                    onTraceBoardClick = { opens++ },
                    onCharSelectionClick = {}
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.analysis_screen_total_produced)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.analysis_screen_in_stock)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.analysis_screen_average_price)).assertIsDisplayed()
        capture("finance", compose.onRoot())
        compose.onNodeWithText(context.getString(R.string.trace_board_button)).performClick()
        compose.runOnIdle { assertEquals(1, opens) }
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

package com.zaroslikov.desing

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.desing.components.BaseOutlinedTextNew
import com.zaroslikov.desing.components.GradientButton
import com.zaroslikov.desing.components.feature.FermaConfirmDialog
import com.zaroslikov.desing.components.feature.FermaTextField
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.bodyFontFamily
import com.zaroslikov.desing.theme.textBold_20
import com.zaroslikov.desing.theme.text_16
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FermaComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun bareContentUsesGraphiteTextAndNestedLightExportResetsIt() {
        compose.setContent {
            FermaCompose2Theme(darkTheme = true) {
                assertEquals(Color(0xFFF5F5F5), LocalContentColor.current)
                FermaCompose2Theme(darkTheme = false) {
                    assertEquals(Color.Black, LocalContentColor.current)
                }
                assertEquals(MaterialTheme.colorScheme.onBackground, LocalContentColor.current)
            }
        }
    }

    @Test
    fun sharedStylesInheritTheActiveMaterialTypography() {
        compose.setContent {
            FermaCompose2Theme(darkTheme = false) {
                assertEquals(Color(0xFF00C950), MaterialTheme.colorScheme.primary)
                assertEquals(bodyFontFamily, text_16.fontFamily)
                val typography = MaterialTheme.typography
                MaterialTheme(
                    typography = typography.copy(
                        titleMedium = typography.titleMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                ) {
                    assertEquals(FontFamily.Monospace, textBold_20.fontFamily)
                    assertEquals(FontWeight.SemiBold, textBold_20.fontWeight)
                    assertEquals(20.sp, textBold_20.fontSize)
                }
            }
        }
    }

    @Test
    fun fieldClearsSupportingErrorAfterValidInput() {
        var value by mutableStateOf("")
        compose.setContent {
            FermaCompose2Theme {
                FermaTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Название",
                    isError = value.isBlank(),
                    errorText = "Введите название"
                )
            }
        }

        compose.onNodeWithText("Введите название").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Сено")
        compose.onNodeWithText("Сено").assertIsDisplayed()
        compose.onNodeWithText("Введите название").assertDoesNotExist()
    }

    @Test
    fun formAcceptsExternalSuffixAndSubmitsLengthLimitedValue() {
        val suffix = android.R.string.ok
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var value by mutableStateOf("")
        val submitted = mutableListOf<String>()
        compose.setContent {
            FermaCompose2Theme {
                Column {
                    BaseOutlinedTextNew(
                        value = value,
                        onValueChange = { value = it },
                        suffixRes = suffix,
                        intResSup = R.string.error_missing_quantity,
                        maxLength = 3
                    )
                    GradientButton(
                        colors = listOf(Color.Green, Color.Blue),
                        text = "Сохранить",
                        prefixIconRes = R.drawable.icon_check,
                        enabled = value.isNotEmpty(),
                        onClick = { submitted.add(value) }
                    )
                }
            }
        }

        compose.onNodeWithText(context.getString(suffix), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("1234")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertEquals(listOf("123"), submitted) }
    }

    @Test
    fun cancellingDestructiveDialogOnlyCallsDismiss() {
        val actions = mutableListOf<String>()
        compose.setContent {
            FermaCompose2Theme {
                FermaConfirmDialog(
                    title = "Удалить запись?",
                    text = "Отменить действие нельзя",
                    confirmText = "Удалить",
                    onConfirm = { actions.add("confirm") },
                    onDismiss = { actions.add("dismiss") }
                )
            }
        }

        compose.onNodeWithText("Отмена").performClick()
        compose.runOnIdle { assertEquals(listOf("dismiss"), actions) }
    }
}

package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.fermacompose2.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SectionPickerThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun nativePickersUseTheAppThemeEvenWhenAndroidDisagrees() {
        val systemDark = mutableStateOf(false)
        val appDark = mutableStateOf(false)
        lateinit var picker: Pair<Context, Int>
        compose.setContent {
            val base = LocalContext.current
            val host = remember(base, systemDark.value) {
                val mode = if (systemDark.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                ContextThemeWrapper(base, R.style.Theme_FermaCompose2).apply {
                    applyOverrideConfiguration(Configuration().apply { uiMode = mode })
                }
            }
            CompositionLocalProvider(
                LocalContext provides host,
                LocalConfiguration provides host.resources.configuration
            ) {
                FermaCompose2Theme(darkTheme = appDark.value) {
                    val theme = rememberSectionPickerTheme()
                    SideEffect { picker = theme }
                }
            }
        }

        fun colors(system: Boolean, app: Boolean): List<Pair<Int, Int>> {
            compose.runOnIdle {
                systemDark.value = system
                appDark.value = app
            }
            return compose.runOnIdle {
                val (context, theme) = picker
                val date = DatePickerDialog(context, theme, null, 2026, 11, 31)
                val time = TimePickerDialog(context, theme, null, 12, 0, true)
                listOf(date, time).map { dialog ->
                    val attrs = dialog.context.obtainStyledAttributes(
                        intArrayOf(android.R.attr.colorBackground, android.R.attr.textColorPrimary)
                    )
                    try {
                        attrs.getColor(0, 0) to requireNotNull(attrs.getColorStateList(1)).defaultColor
                    } finally {
                        attrs.recycle()
                        dialog.dismiss()
                    }
                }
            }
        }

        val light = colors(system = false, app = false)
        val dark = colors(system = false, app = true)
        assertEquals(dark, colors(system = true, app = true))
        assertEquals(light, colors(system = true, app = false))
        light.forEach { (surface, text) -> assertTrue(Color(surface).luminance() > Color(text).luminance()) }
        dark.forEach { (surface, text) ->
            assertEquals(Color(0xFF252525), Color(surface))
            assertEquals(Color(0xFFF5F5F5), Color(text))
        }
    }
}

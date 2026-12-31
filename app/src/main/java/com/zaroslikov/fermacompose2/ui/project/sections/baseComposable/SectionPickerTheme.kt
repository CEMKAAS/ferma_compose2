package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.R

/** Нулевая тема сохраняет отдельные системные стили выбора даты и времени. */
@Composable
internal fun rememberSectionPickerTheme(): Pair<Context, Int> {
    val context = LocalContext.current
    val dark = fermaColors.isDark
    val systemDark = isSystemInDarkTheme()
    return remember(context, dark, systemDark) {
        when {
            dark -> context to R.style.Theme_FermaCompose2_Picker
            !systemDark -> context to 0
            // До Android 12 ночная конфигурация Activity может отличаться от темы приложения.
            else -> ContextThemeWrapper(context, R.style.Theme_FermaCompose2).apply {
                applyOverrideConfiguration(Configuration().apply { uiMode = Configuration.UI_MODE_NIGHT_NO })
            } to 0
        }
    }
}

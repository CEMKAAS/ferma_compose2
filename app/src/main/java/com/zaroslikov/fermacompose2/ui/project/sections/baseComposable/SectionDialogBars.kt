package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.zaroslikov.desing.theme.fermaColors

/** У полноэкранного диалога отдельное окно, настройки панелей Activity на него не действуют. */
@Composable
internal fun SectionDialogBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val lightBars = !fermaColors.isDark
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }
}

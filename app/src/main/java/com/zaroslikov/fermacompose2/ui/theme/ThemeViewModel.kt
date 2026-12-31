package com.zaroslikov.fermacompose2.ui.theme

import android.content.Context
import android.util.Log
import androidx.compose.runtime.compositionLocalOf
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.utils.SnackbarController
import com.zaroslikov.fermacompose2.utils.SnackbarEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

private val Context.appearance by preferencesDataStore(
    name = "appearance",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
private val modeKey = stringPreferencesKey("theme")

internal data class ThemeSelection(val mode: ThemeMode, val onSelect: (ThemeMode) -> Unit)

internal val LocalThemeSelection = compositionLocalOf<ThemeSelection> {
    error("Тема приложения не задана")
}

// Если настроек ещё нет, при сбое открываем приложение в системной теме.
// После успешного чтения сохраняем уже применённую тему до восстановления DataStore.
internal fun Flow<ThemeMode>.recoverThemeReads(report: (IOException) -> Unit): Flow<ThemeMode> = flow {
    var hasMode = false
    this@recoverThemeReads.retryWhen { cause, attempt ->
        if (cause !is IOException) return@retryWhen false
        if (attempt == 0L) report(cause)
        if (!hasMode) emit(ThemeMode.SYSTEM)
        delay(1_000L shl attempt.coerceAtMost(5).toInt())
        true
    }.collect {
        hasMode = true
        emit(it)
    }
}

@HiltViewModel
class ThemeViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {
    // До первого чтения оставляем заставку, чтобы не показывать промежуточную тему.
    val mode: StateFlow<ThemeMode?> = context.appearance.data
        .map { ThemeMode.fromCode(it[modeKey]) }
        .recoverThemeReads { Log.w("Theme", "Не удалось прочитать тему приложения", it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun select(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                context.appearance.edit { it[modeKey] = mode.code }
            } catch (_: IOException) {
                SnackbarController.sendEvent(SnackbarEvent(context.getString(R.string.settings_theme_save_error)))
            }
        }
    }
}

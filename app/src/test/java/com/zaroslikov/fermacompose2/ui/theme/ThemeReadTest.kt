package com.zaroslikov.fermacompose2.ui.theme

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class ThemeReadTest {
    @Test
    fun initialReadFailureReleasesSplashAndContinuesObservingChoices() = runBlocking {
        var firstRead = true
        val errors = mutableListOf<IOException>()
        val modes = flow {
            if (firstRead) {
                firstRead = false
                throw IOException()
            }
            emit(ThemeMode.LIGHT)
            emit(ThemeMode.DARK)
        }.recoverThemeReads { errors.add(it) }.toList()

        assertEquals(1, errors.size)
        assertEquals(listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK), modes)
    }

    @Test
    fun laterReadFailureDoesNotReplaceTheSavedChoiceWithSystem() = runBlocking {
        var firstRead = true
        val modes = flow {
            if (firstRead) {
                firstRead = false
                emit(ThemeMode.DARK)
                throw IOException()
            }
            emit(ThemeMode.LIGHT)
        }.recoverThemeReads {}.toList()

        assertEquals(listOf(ThemeMode.DARK, ThemeMode.LIGHT), modes)
    }
}

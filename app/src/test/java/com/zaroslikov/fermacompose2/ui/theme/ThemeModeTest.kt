package com.zaroslikov.fermacompose2.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun unknownOrAbsentPreferenceFollowsAndroid() {
        for (code in listOf(null, "", "unknown")) {
            assertEquals(ThemeMode.SYSTEM, ThemeMode.fromCode(code))
        }
    }

    @Test
    fun storedValuesAreStableAndIndependentOfProject() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromCode("system"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromCode("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromCode("dark"))
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromCode(it.code)) }
    }

    @Test
    fun onlySystemModeTracksConfigurationChanges() {
        for (systemDark in listOf(false, true)) {
            assertEquals(systemDark, ThemeMode.SYSTEM.isDark(systemDark))
            assertTrue(ThemeMode.DARK.isDark(systemDark))
            assertFalse(ThemeMode.LIGHT.isDark(systemDark))
        }
    }
}

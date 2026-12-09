package de.adfreeassist

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun powerColorsDistinguishEnabledAndDisabled() {
        assertEquals(0xFF53EC9A, powerGlowColor(true))
        assertEquals(0xFFFF6578, powerGlowColor(false))
    }

    @Test fun oldAndUnknownValuesUseSafeDefaults() {
        val prefs = mutablePreferencesOf(themeKey to "UNKNOWN", languageKey to "xx", buttonStyleKey to "UNKNOWN")
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertEquals(AppLanguage.SYSTEM, prefs.appLanguage)
        assertEquals(ProtectionButtonStyle.CLASSIC, prefs.buttonStyle)
    }

    @Test fun choicesAreIndependentAndSystemThemeFollowsDevice() {
        val prefs = mutablePreferencesOf(themeKey to "DARK", languageKey to "es", buttonStyleKey to "POWER")
        assertTrue(prefs.themeMode.isDark(false))
        assertEquals(AppLanguage.SPANISH, prefs.appLanguage)
        assertEquals(ProtectionButtonStyle.POWER, prefs.buttonStyle)
        assertFalse(ThemeMode.LIGHT.isDark(true))
        assertTrue(ThemeMode.SYSTEM.isDark(true))
        assertFalse(ThemeMode.SYSTEM.isDark(false))
    }
}

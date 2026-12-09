package de.adfreeassist

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test

class ProtectionSettingsTest {
    @Test fun mainSwitchEnablesProtectionFromLegacyPausedSettings() {
        val prefs = mutablePreferencesOf(
            Option.ENABLED.key to true,
            Option.SKIP.key to false,
            booleanPreferencesKey("background") to false,
            Option.MUTE.key to false
        )
        assertFalse(prefs.protectionEnabled)
        prefs.setProtection(true)
        assertTrue(prefs.protectionEnabled)
        assertFalse(prefs.enabled(Option.MUTE))
        prefs.setProtection(false)
        assertFalse(prefs.protectionEnabled)
    }

    @Test fun previousActiveConfigurationRemainsActive() {
        val prefs = mutablePreferencesOf(Option.ENABLED.key to true)
        assertTrue(prefs.protectionEnabled)
    }
}

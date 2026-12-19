package de.adfreeassist

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test

class ProtectionSettingsTest {
    @Test fun androidServiceListAcceptsBothComponentFormatsAndRejectsOtherServices() {
        val fullName = "de.adfreeassist/de.adfreeassist.AdService"
        val shortName = "de.adfreeassist/.AdService"
        assertTrue(containsEnabledService("com.other/.Service:$shortName", fullName, shortName))
        assertTrue(containsEnabledService(fullName, fullName, shortName))
        assertFalse(containsEnabledService("", fullName, shortName))
        assertFalse(containsEnabledService("${shortName}Other:com.other/.Service", fullName, shortName))
    }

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

    @Test fun toggleRequestTakesEffectBeforePreferencesAreSaved() {
        assertFalse(effectiveProtection(true, ProtectionChange(enabled = false, saving = true)))
        assertTrue(effectiveProtection(false, ProtectionChange(enabled = true, saving = true)))
        assertTrue(effectiveProtection(true, null))
    }

    @Test fun homeShowsActiveOnlyWithPermissionAndARunningService() {
        assertEquals(Activation.OFF, activationStatus(false, true, Protection.AD))
        assertEquals(Activation.PERMISSION_REQUIRED, activationStatus(true, false, Protection.WAITING))
        assertEquals(Activation.STARTING, activationStatus(true, true, Protection.DISCONNECTED))
        assertEquals(Activation.STARTING, activationStatus(true, true, Protection.PAUSED))
        assertEquals(Activation.ON, activationStatus(true, true, Protection.WAITING))
    }

    @Test fun previousActiveConfigurationRemainsActive() {
        val prefs = mutablePreferencesOf(Option.ENABLED.key to true)
        assertTrue(prefs.protectionEnabled)
    }
}

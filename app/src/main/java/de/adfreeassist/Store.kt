package de.adfreeassist

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal val Context.store by preferencesDataStore("adfree")
internal enum class Option(val labelRes: Int, val default: Boolean) {
    ENABLED(R.string.protection_activate, false),
    SKIP(R.string.option_skip, true),
    MUTE(R.string.option_mute, true),
    RESTORE(R.string.option_restore, true),
    NOTIFY(R.string.option_notify, false),
    STATS(R.string.option_stats, true),
    EXPERIMENTS(R.string.option_experiments, false),
    SETUP(R.string.setup_complete, false);
    val key = booleanPreferencesKey(name.lowercase())
}
internal fun Preferences.enabled(option: Option) = this[option.key] ?: option.default
// Read the former pause setting until the user next operates the main switch.
private val legacyBackground = booleanPreferencesKey("background")
internal val Preferences.protectionEnabled
    get() = enabled(Option.ENABLED) && enabled(Option.SKIP) && this[legacyBackground] != false
internal fun MutablePreferences.setProtection(enabled: Boolean) {
    this[Option.ENABLED.key] = enabled
    remove(legacyBackground)
    if (enabled) remove(Option.SKIP.key)
}
internal val skipped = longPreferencesKey("skipped")
internal val silenced = longPreferencesKey("silenced")

internal data class ProtectionChange(val enabled: Boolean, val saving: Boolean)
internal val protectionChange = MutableStateFlow<ProtectionChange?>(null)
internal val protectionSaveFailed = MutableStateFlow(false)
private val protectionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

internal fun Context.changeProtection(enabled: Boolean) {
    val previous = protectionChange.value
    if (previous?.saving == true) return
    protectionSaveFailed.value = false
    protectionChange.value = ProtectionChange(enabled, saving = true)
    val dataStore = applicationContext.store
    protectionScope.launch {
        try {
            dataStore.edit { it.setProtection(enabled) }
            protectionChange.value = ProtectionChange(enabled, saving = false)
        } catch (_: IOException) {
            protectionChange.value = previous
            protectionSaveFailed.value = true
        }
    }
}

internal fun effectiveProtection(saved: Boolean, change: ProtectionChange?) = change?.enabled ?: saved

internal fun containsEnabledService(services: String, fullName: String, shortName: String): Boolean =
    services.split(':').any { it == fullName || it == shortName }

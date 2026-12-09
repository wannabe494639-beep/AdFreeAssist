package de.adfreeassist

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore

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

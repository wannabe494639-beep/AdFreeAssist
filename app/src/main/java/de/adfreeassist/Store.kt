package de.adfreeassist

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore

internal val Context.store by preferencesDataStore("adfree")
internal enum class Option(val label: String, val default: Boolean) {
    ENABLED("Schutz aktivieren", false),
    SKIP("Werbung automatisch überspringen", true),
    MUTE("Werbung automatisch stummschalten", true),
    RESTORE("Lautstärke nach Werbung wiederherstellen", true),
    NOTIFY("Statusbenachrichtigung", false),
    STATS("Lokale Statistiken erfassen", true),
    EXPERIMENTS("Experimentelle Funktionen", false),
    SETUP("Einrichtung abgeschlossen", false);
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

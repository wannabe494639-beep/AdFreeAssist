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
    BACKGROUND("In YouTube im Hintergrund arbeiten", true),
    NOTIFY("Statusbenachrichtigung", false),
    STATS("Lokale Statistiken erfassen", true),
    EXPERIMENTS("Experimentelle Funktionen", false),
    SETUP("Einrichtung abgeschlossen", false);
    val key = booleanPreferencesKey(name.lowercase())
}
internal fun Preferences.enabled(option: Option) = this[option.key] ?: option.default
internal val skipped = longPreferencesKey("skipped")
internal val silenced = longPreferencesKey("silenced")

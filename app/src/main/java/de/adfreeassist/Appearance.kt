package de.adfreeassist

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.Locale

internal enum class ThemeMode(val labelRes: Int) {
    SYSTEM(R.string.system_setting), LIGHT(R.string.theme_light), DARK(R.string.theme_dark);

    fun isDark(systemDark: Boolean) = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

internal enum class AppLanguage(val tag: String?, val nativeName: String? = null) {
    SYSTEM(null), GERMAN("de", "Deutsch"), ENGLISH("en", "English"), SPANISH("es", "Español")
}

internal enum class ProtectionButtonStyle(val labelRes: Int) {
    CLASSIC(R.string.button_classic), POWER(R.string.button_power)
}

internal val themeKey = stringPreferencesKey("theme")
internal val languageKey = stringPreferencesKey("language")
internal val buttonStyleKey = stringPreferencesKey("protection_button_style")

internal val Preferences.themeMode get() = ThemeMode.entries.find { it.name == this[themeKey] } ?: ThemeMode.SYSTEM
internal val Preferences.appLanguage get() = AppLanguage.entries.find { it.tag == this[languageKey] } ?: AppLanguage.SYSTEM
internal val Preferences.buttonStyle
    get() = ProtectionButtonStyle.entries.find { it.name == this[buttonStyleKey] } ?: ProtectionButtonStyle.CLASSIC

internal fun localizedContext(context: Context, language: AppLanguage): Context {
    val tag = language.tag ?: return context
    val config = Configuration(context.resources.configuration)
    config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
    return context.createConfigurationContext(config)
}

internal fun powerGlowColor(enabled: Boolean): Long =
    if (enabled) 0xFF53EC9A else 0xFFFF6578

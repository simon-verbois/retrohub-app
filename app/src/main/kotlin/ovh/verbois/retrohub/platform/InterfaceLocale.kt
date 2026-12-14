package ovh.verbois.retrohub.platform

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import ovh.verbois.retrohub.core.InterfaceLanguage
import java.util.Locale

/**
 * The per-app interface language. From Android 13 the system keeps it ([LocaleManager]), shows it in the
 * system settings (`res/xml/locales_config.xml`) and recreates the activities. Before, the choice is kept
 * in private preferences and applied as the process default locale and to the main activity's context.
 */
class InterfaceLocale(context: Context) {
    private val context = context.applicationContext
    private val preferences = this.context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val systemLocales: LocaleList = android.content.res.Resources.getSystem().configuration.locales

    /** The chosen language, or null when the app follows the system. */
    fun current(): InterfaceLanguage? = if (Build.VERSION.SDK_INT >= 33) {
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        if (locales.isEmpty) null else InterfaceLanguage.fromTag(locales[0].toLanguageTag())
    } else {
        InterfaceLanguage.fromTag(preferences.getString(KEY, null))
    }

    fun set(language: InterfaceLanguage?) {
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
            context.getSystemService(LocaleManager::class.java).applicationLocales = locales
        } else {
            preferences.edit { if (language == null) remove(KEY) else putString(KEY, language.tag) }
            applyDefault()
        }
    }

    /** Before Android 13: makes the chosen language the process default (Compose and string resources read it). */
    fun applyDefault() {
        if (Build.VERSION.SDK_INT >= 33) return
        val language = InterfaceLanguage.fromTag(preferences.getString(KEY, null))
        val locales = if (language == null) systemLocales else LocaleList(Locale.forLanguageTag(language.tag))
        Locale.setDefault(locales[0])
        LocaleList.setDefault(locales)
    }

    /** Before Android 13: [base] with the chosen language, for the Android resources an activity reads. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val language = InterfaceLanguage.fromTag(preferences.getString(KEY, null)) ?: return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocales(LocaleList(Locale.forLanguageTag(language.tag)))
        return base.createConfigurationContext(configuration)
    }

    private companion object {
        const val PREFERENCES = "interface_language"
        const val KEY = "tag"
    }
}

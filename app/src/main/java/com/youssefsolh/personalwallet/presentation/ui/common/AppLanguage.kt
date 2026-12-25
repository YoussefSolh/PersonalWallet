package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import com.youssefsolh.personalwallet.R
import java.util.Locale

/**
 * The languages the app is translated into. English and the nine others with the most
 * speakers. Each needs a values folder and a line in res/xml/locales_config.xml.
 *
 * A language is always used together with the country of the phone: someone in Mexico who
 * chooses Spanish keeps writing 1,234.50, and the week keeps starting on the same day.
 */
enum class AppLanguage(
    val tag: String,
    @StringRes val nameRes: Int,
    /** Named where it depends on the country: "Chinese in Taiwan" alone means the traditional one. */
    private val script: String = ""
) {
    ENGLISH("en", R.string.language_en),
    CHINESE("zh", R.string.language_zh, script = "hans"),
    HINDI("hi", R.string.language_hi),
    SPANISH("es", R.string.language_es),
    ARABIC("ar", R.string.language_ar),
    FRENCH("fr", R.string.language_fr),
    BENGALI("bn", R.string.language_bn),
    PORTUGUESE("pt", R.string.language_pt),
    RUSSIAN("ru", R.string.language_ru),
    INDONESIAN("id", R.string.language_id);

    /** The language as it is used in [country], a two-letter code, or empty when it is not known. */
    fun localeIn(country: String): Locale =
        Locale.Builder().setLanguageTag(tag).setScript(script).setRegion(country).build()

    companion object {
        /** The language chosen for the app, or null when it follows the device. */
        fun current(): AppLanguage? = AppCompatDelegate.getApplicationLocales()[0]?.let(::of)

        private fun of(locale: Locale): AppLanguage? =
            // Compared as locales: Indonesian is "in" to older versions of Java and "id" to newer ones
            entries.firstOrNull { Locale.forLanguageTag(it.tag).language == locale.language }

        /** The language of the texts on a phone in [locale]: English wherever the app has no translation. */
        fun ofTexts(locale: Locale): Locale = if (of(locale) != null) locale else Locale.ENGLISH

        /** Changes the language of the app; null follows the device. The screen is rebuilt in it. */
        fun choose(context: Context, language: AppLanguage?) = AppCompatDelegate.setApplicationLocales(
            if (language == null) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.create(language.localeIn(countryOf(context)))
            }
        )

        /**
         * Adds the country to a language that was chosen without one, by an earlier version of
         * the app or in the system's settings. Does nothing for any other choice.
         */
        fun completeChoice(context: Context) {
            val chosen = AppCompatDelegate.getApplicationLocales()[0] ?: return
            if (chosen.country.isEmpty() && countryOf(context).isNotEmpty()) choose(context, of(chosen) ?: return)
        }

        /** The country of the phone's language, also while the app has another language. */
        private fun countryOf(context: Context): String {
            val languages = LocaleManagerCompat.getSystemLocales(context)
            return (0 until languages.size()).firstNotNullOfOrNull { index ->
                languages[index]?.country?.takeIf { it.isNotEmpty() }
            }.orEmpty()
        }
    }
}

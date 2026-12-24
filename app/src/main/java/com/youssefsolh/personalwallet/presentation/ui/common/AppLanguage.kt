package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.youssefsolh.personalwallet.R
import java.util.Locale

/**
 * The languages the app is translated into. English and the nine others with the most
 * speakers. Each needs a values folder and a line in res/xml/locales_config.xml.
 */
enum class AppLanguage(val tag: String, @StringRes val nameRes: Int) {
    ENGLISH("en", R.string.language_en),
    CHINESE("zh", R.string.language_zh),
    HINDI("hi", R.string.language_hi),
    SPANISH("es", R.string.language_es),
    ARABIC("ar", R.string.language_ar),
    FRENCH("fr", R.string.language_fr),
    BENGALI("bn", R.string.language_bn),
    PORTUGUESE("pt", R.string.language_pt),
    RUSSIAN("ru", R.string.language_ru),
    INDONESIAN("id", R.string.language_id);

    companion object {
        /** The language chosen for the app, or null when it follows the device. */
        fun current(): AppLanguage? {
            val chosen = AppCompatDelegate.getApplicationLocales()[0] ?: return null
            // Compared as locales: Indonesian is "in" to older versions of Java and "id" to newer ones
            return entries.firstOrNull { Locale.forLanguageTag(it.tag).language == chosen.language }
        }

        /** Changes the language of the app; null follows the device. The screen is rebuilt in it. */
        fun choose(language: AppLanguage?) = AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(language?.tag.orEmpty())
        )
    }
}

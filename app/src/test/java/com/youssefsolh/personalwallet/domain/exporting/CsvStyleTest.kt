package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.util.Locale

class CsvStyleTest {

    private fun assertStyle(expected: CsvStyle, vararg tags: String) = tags.forEach { tag ->
        assertWithMessage(tag).that(CsvStyle.of(Locale.forLanguageTag(tag))).isEqualTo(expected)
    }

    @Test
    fun `commas between the columns where decimals follow a point`() {
        assertStyle(CsvStyle(',', '.'), "en-US", "en-GB", "en-IN", "hi-IN", "bn-BD", "zh-CN", "es-MX", "es-US", "ja-JP")
    }

    @Test
    fun `semicolons between the columns where decimals follow a comma`() {
        assertStyle(CsvStyle(';', ','), "es-ES", "es-AR", "fr-FR", "pt-BR", "ru-RU", "id-ID", "de-DE", "fr-CA")
    }

    @Test
    fun `semicolons and a point in Switzerland and in Arabic, whatever digits the language has`() {
        assertStyle(CsvStyle(';', '.'), "ar-EG", "ar-SA", "ar-AE", "de-CH")
    }

    @Test
    fun `the two are never the same sign, in any region of the languages of the app`() {
        val languages = setOf("en", "zh", "hi", "es", "ar", "fr", "bn", "pt", "ru", "id")
        val locales = Locale.getAvailableLocales().filter { it.toLanguageTag().substringBefore('-') in languages }
        assertWithMessage("regions").that(locales.size).isAtLeast(100)
        for (locale in locales) {
            val style = CsvStyle.of(locale)
            assertWithMessage(locale.toString()).that(style.separator).isAnyOf(',', ';')
            assertWithMessage(locale.toString()).that(style.decimalSign).isAnyOf(',', '.')
            assertWithMessage(locale.toString()).that(style.separator).isNotEqualTo(style.decimalSign)
        }
    }
}

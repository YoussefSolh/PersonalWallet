package com.youssefsolh.personalwallet.presentation.ui.common

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class AppLanguageTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val localeManager = context.getSystemService(LocaleManager::class.java)

    /** A text of the app where the language of the app comes first and those of the phone after it. */
    private fun textIn(vararg locales: Locale): String = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply { setLocales(LocaleList(*locales)) }
    ).getString(R.string.error_amount_required)

    @Test
    fun `every language is found in every country`() {
        for (language in AppLanguage.entries) {
            val text = textIn(Locale.forLanguageTag(language.tag))
            for (country in Locale.getISOCountries()) {
                assertWithMessage("${language.tag} in $country")
                    .that(textIn(language.localeIn(country), Locale("ar", "EG"), Locale.US)).isEqualTo(text)
            }
        }
        assertThat(AppLanguage.entries.map { textIn(Locale.forLanguageTag(it.tag)) }.toSet()).hasSize(10)
    }

    @Test
    fun `a language is used the way it is used in the country of the phone`() {
        assertThat(AppLanguage.SPANISH.localeIn("MX")).isEqualTo(Locale("es", "MX"))
        assertThat(AppLanguage.CHINESE.localeIn("TW").toLanguageTag()).isEqualTo("zh-Hans-TW")
        assertThat(AppLanguage.INDONESIAN.localeIn("MY")).isEqualTo(Locale("in", "MY"))
        // A phone that does not say where it is
        assertThat(AppLanguage.SPANISH.localeIn("")).isEqualTo(Locale("es"))
    }

    /** Not English, only because some library in the app speaks German. */
    @Test
    fun `a phone in a language without translation gets the next of its languages`() {
        assertThat(textIn(Locale.GERMAN, Locale.FRENCH, Locale.US)).isEqualTo(textIn(Locale.FRENCH))
    }

    @Test
    fun `the build keeps the languages of the app, and Android offers the same ones`() {
        val tags = AppLanguage.entries.map { it.tag }
        val offered = Regex("android:name=\"(\\w+)\"").findAll(File("src/main/res/xml/locales_config.xml").readText())
        assertThat(offered.map { it.groupValues[1] }.toList()).containsExactlyElementsIn(tags)

        val kept = checkNotNull(Regex("localeFilters \\+= listOf\\((.*)\\)").find(File("build.gradle.kts").readText())).groupValues[1]
        // The folders of the resources still have the old name for Indonesian
        assertThat(kept.split(", ").map { it.trim('"') }).containsExactlyElementsIn(tags.map { if (it == "id") "in" else it })
    }

    @Test
    fun `a list of names has the language of the sentence it stands in`() {
        val names = listOf("Cash", "Trip", "Bank")
        assertThat(formatList(names, Locale.FRANCE)).isEqualTo("Cash, Trip et Bank")
        // The app has no German, so there the sentence is an English one
        assertThat(formatList(names, Locale.GERMANY)).isEqualTo(formatList(names, Locale.US))
    }

    /** The languages in the settings of the phone, whatever the app has chosen for itself. */
    @Suppress("DEPRECATION")
    private fun phoneIn(vararg locales: String) = with(Resources.getSystem()) {
        updateConfiguration(
            Configuration(configuration).apply { setLocales(LocaleList.forLanguageTags(locales.joinToString(","))) },
            displayMetrics
        )
    }

    private fun <T> inApp(block: (AppCompatActivity) -> T): T =
        Robolectric.buildActivity(AppCompatActivity::class.java).use { controller ->
            controller.get().setTheme(R.style.Theme_PersonalWallet)
            controller.setup()
            block(controller.get())
        }

    private val chosen: String get() = localeManager.getApplicationLocales(context.packageName).toLanguageTags()

    @Test
    fun `choosing a language keeps the country, and choosing none follows the phone`() {
        phoneIn("en-MX")
        inApp { app ->
            AppLanguage.choose(app, AppLanguage.SPANISH)
            assertThat(chosen).isEqualTo("es-MX")
            assertThat(AppLanguage.current()).isEqualTo(AppLanguage.SPANISH)

            AppLanguage.choose(app, null)
            assertThat(chosen).isEmpty()
            assertThat(AppLanguage.current()).isNull()
        }
    }

    @Test
    fun `the first language of the phone that has a country counts`() {
        phoneIn("eo", "en-EG", "en-US")
        inApp { app ->
            AppLanguage.choose(app, AppLanguage.ENGLISH)
            assertThat(chosen).isEqualTo("en-EG")
        }
    }

    @Test
    fun `a choice without a country gets one, and any other stays as it is`() {
        phoneIn("en-EG")
        inApp { app ->
            for ((before, after) in listOf("es" to "es-EG", "zh" to "zh-Hans-EG", "es-ES" to "es-ES", "" to "")) {
                localeManager.setApplicationLocales(LocaleList.forLanguageTags(before))
                AppLanguage.completeChoice(app)
                assertThat(chosen).isEqualTo(after)
            }
        }
        phoneIn("eo")
        inApp { app ->
            localeManager.setApplicationLocales(LocaleList.forLanguageTags("es"))
            AppLanguage.completeChoice(app)
            assertThat(chosen).isEqualTo("es")
        }
    }
}

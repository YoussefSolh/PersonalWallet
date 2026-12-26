package com.youssefsolh.personalwallet.presentation.help

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.ui.screen.SECTIONS_OF_FEATURES
import com.youssefsolh.personalwallet.presentation.ui.screen.sectionsIn
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WhatsNewTest {

    private class Settings : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val settings = Settings()
    private var isFirstInstall = false

    private val memory get() = WhatsNewMemory(settings) { isFirstInstall }
    private val notice get() = WhatsNewNotice(memory)
    private suspend fun shown(): HomeNotice? = notice.observe().first()

    @Test
    fun `a new user is not told what is new, also not later`() = runTest {
        isFirstInstall = true
        assertThat(shown()).isNull()
        // Android knows that the app was updated, for example by a version that only mends something
        isFirstInstall = false
        assertThat(shown()).isNull()
    }

    @Test
    fun `after an update Home points to the news until they have been seen`() = runTest {
        val notice = shown()!!
        assertThat(notice.destination).isEqualTo(WhatsNewRoute)
        assertThat(notice.importance).isEqualTo(HomeNotice.Importance.HINT)
        assertThat(shown()).isNotNull()

        memory.markSeen()
        assertThat(shown()).isNull()
    }

    @Test
    fun `whoever closes the hint does not see it again`() = runTest {
        assertThat(shown()).isNotNull()
        notice.onDismissed()
        assertThat(shown()).isNull()
    }

    private fun hidden(language: String) = Feature.entries.filterNot { it.isOffered(language) }

    @Test
    fun `where something is not offered, neither the news nor help nor the privacy page speak of it`() {
        for (language in listOf("en", "ru", "in", "de")) {
            val hidden = hidden(language)
            assertThat(HelpTopic.shownIn(language)).isEqualTo(HelpTopic.entries.filter { it.feature !in hidden })
            assertThat(sectionsIn(language).mapNotNull { SECTIONS_OF_FEATURES[it.first] }).containsExactlyElementsIn(Feature.entries - hidden.toSet())
            assertThat(WhatsNew.V0_8_0.morePointsIn(language)).hasSize(WhatsNew.V0_8_0.pointsOfFeatures.keys.count { it !in hidden })
        }
        assertThat(WhatsNew.shownIn("en")).isEqualTo(WhatsNew.entries)
        assertThat(WhatsNew.shownIn("de")).isEqualTo(WhatsNew.entries - WhatsNew.V0_5_0)
        assertThat(hidden("de")).contains(Feature.SENTENCES)
    }

    /** The lists of what is offered change. These rules hold for any of them. */
    @Test
    fun `a feature is spoken of only in its languages, and nowhere without any`() {
        val nothing: (Feature, String) -> Boolean = { _, _ -> false }
        assertThat(WhatsNew.V0_8_0.morePointsIn("fr", nothing)).isEmpty()
        assertThat(HelpTopic.shownIn("fr", nothing)).containsNoneOf(HelpTopic.SENTENCE, HelpTopic.ASK, HelpTopic.RECEIPT)
        assertThat(sectionsIn("fr", nothing).map { it.first }).containsNoneIn(SECTIONS_OF_FEATURES.keys)

        val questionsInFrench: (Feature, String) -> Boolean = { feature, language -> feature == Feature.QUESTIONS && language == "fr" }
        assertThat(WhatsNew.V0_8_0.morePointsIn("fr", questionsInFrench)).containsExactly(R.string.whats_new_ask)
        assertThat(HelpTopic.shownIn("fr", questionsInFrench) - HelpTopic.shownIn("en", questionsInFrench).toSet()).containsExactly(HelpTopic.ASK)
        assertThat(sectionsIn("fr", questionsInFrench) - sectionsIn("en", questionsInFrench).toSet())
            .containsExactly(R.string.ask_title to R.string.privacy_ask_text)
    }

    @Test
    fun `sentences were no news of 0_5_0 in Russian, because they came later`() {
        assertThat(WhatsNew.shownIn("ru")).isEqualTo(WhatsNew.entries - WhatsNew.V0_5_0)
    }

    /** What Home shows someone who knew the news up to [known], on a phone in [language]. */
    private suspend fun isShown(known: WhatsNew, language: String): Boolean {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag(language))
            settings.edit { it[stringPreferencesKey("whats_new_known")] = known.version }
            return shown() != null
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `Home points to the newest entry that has something to say in the language`() = runTest {
        for (language in listOf("en", "ru")) {
            assertThat(isShown(known = WhatsNew.V0_4_0, language = language)).isTrue()
            // The entry of 0.5.0 is not for Russian. Whoever knows it has still not seen the one after it
            assertThat(isShown(known = WhatsNew.V0_5_0, language = language)).isTrue()
            assertThat(isShown(known = WhatsNew.newest, language = language)).isFalse()
        }
    }

    @Test
    fun `the newest version comes first, and this version is not newer than the list`() {
        val versions = WhatsNew.entries.map { it.version.split('.').map(String::toInt) }
        val comparator = compareBy<List<Int>>({ it[0] }, { it[1] }, { it[2] })
        assertThat(versions).isInOrder(comparator.reversed())

        // A version that only mends something, such as 0.3.1, does without an entry
        val app = BuildConfig.VERSION_NAME.split('.').take(2).map(String::toInt) + 0
        assertWithMessage("WhatsNew.kt needs an entry for version ${BuildConfig.VERSION_NAME}")
            .that(comparator.compare(app, versions.first())).isAtMost(0)
    }
}

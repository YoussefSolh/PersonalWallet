package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.screen.SECTIONS_OF_FEATURES
import com.youssefsolh.personalwallet.presentation.ui.screen.sectionsIn
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HelpTextsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `answers name buttons and screens as the app does, in every language`() {
        AppLanguage.entries.forEach { language ->
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            HelpTopic.entries.forEach { topic ->
                val names = topic.names.map(context::getString)
                val answer = context.getString(topic.answer, *names.toTypedArray())
                names.forEach { assertWithMessage("$topic in $language").that(answer).contains(it) }
            }
        }
    }

    @Test
    fun `the question about what is left calls it by its name, in every language`() {
        AppLanguage.entries.forEach { language ->
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            assertWithMessage("$language").that(context.getString(R.string.help_left_question))
                .contains(context.getString(R.string.left_title))
        }
    }

    @Test
    fun `every language tells the same news`() {
        WhatsNew.entries.forEach { entry ->
            val points = AppLanguage.entries.associateWith { language ->
                RuntimeEnvironment.setQualifiers("+${language.tag}")
                context.resources.getStringArray(entry.points).size
            }
            assertWithMessage("Points for ${entry.version}: $points").that(points.values.toSet()).hasSize(1)
        }
    }

    /** Nobody would see that one is missing before its feature is offered. */
    @Test
    fun `every feature has its question, its part of the privacy page and its news, in every language`() {
        val everywhere: (Feature, String) -> Boolean = { _, _ -> true }
        val sections = sectionsIn("en", everywhere).filter { it.first in SECTIONS_OF_FEATURES }
        assertThat(sections.map { SECTIONS_OF_FEATURES[it.first] }).containsExactlyElementsIn(Feature.entries)
        val topics = HelpTopic.entries.filter { it.feature != null }
        assertThat(topics.map { it.feature }).containsExactlyElementsIn(Feature.entries)
        val news = WhatsNew.entries.flatMap { it.pointsOfFeatures.entries }
        // Sentences have an entry of their own, 0.5.0
        assertThat(news.map { it.key }).containsExactlyElementsIn(Feature.entries - Feature.SENTENCES)

        val texts = sections.flatMap { listOf(it.first, it.second) } + topics.flatMap { listOf(it.question, it.answer) } + news.map { it.value }
        val english = texts.associateWith { context.getString(it) }
        (AppLanguage.entries - AppLanguage.ENGLISH).forEach { language ->
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            texts.forEach { id ->
                assertWithMessage("${context.resources.getResourceEntryName(id)} in $language").that(context.getString(id)).isNotEqualTo(english[id])
            }
        }
    }
}

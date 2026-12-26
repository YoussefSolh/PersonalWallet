package com.youssefsolh.personalwallet.presentation.ask

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.presentation.help.Feature
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.help.WhatsNew
import com.youssefsolh.personalwallet.presentation.ui.screen.SECTIONS_OF_FEATURES
import com.youssefsolh.personalwallet.presentation.ui.screen.sectionsIn
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Questions can be asked in some languages only. The language of the app counts, and not that of the phone. */
@RunWith(RobolectricTestRunner::class)
class AskLanguageTest {

    @get:Rule
    val rule = createComposeRule()

    private var language by mutableStateOf("en")

    /** The app in [language], on a phone in any other. */
    private fun inLanguage(language: String) = Configuration().apply { setLocale(Locale.forLanguageTag(language)) }

    @Test
    @Config(qualifiers = "fr")
    fun `the way in comes and goes with the language of the app`() {
        rule.setContent {
            CompositionLocalProvider(LocalConfiguration provides inLanguage(language)) {
                if (rememberAskWording() != null) Text(WAY_IN)
            }
        }
        for (code in listOf("en", "es", "pt", "fr", "id", "ar", "bn", "hi", "zh", "ru")) {
            language = code
            rule.waitForIdle()
            rule.onAllNodesWithText(WAY_IN).assertCountEquals(if (code in OFFERED) 1 else 0)
        }
    }

    @Test
    fun `an open page is left when the app changes to a language without questions`() {
        val viewModel = mockk<AskViewModel>(relaxed = true)
        every { viewModel.uiState } returns MutableStateFlow(AskUiState())
        var left = 0
        rule.setContent {
            CompositionLocalProvider(LocalConfiguration provides inLanguage(language)) {
                AskScreen(text = "", onNavigateBack = { left++ }, onOpen = {}, viewModel = viewModel)
            }
        }
        rule.waitForIdle()
        verify(exactly = 1) { viewModel.start("", any()) }
        language = "ru"
        rule.waitForIdle()
        assertThat(left).isEqualTo(0)
        language = "fr"
        rule.waitForIdle()
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `only the languages that passed the exam speak of it`() {
        for (code in listOf("en", "es", "pt", "fr", "in", "id", "ar", "bn", "hi", "zh", "ru", "de")) {
            val isOffered = code in OFFERED || code == "in"
            assertWithMessage(code).that(Feature.QUESTIONS.isOffered(code)).isEqualTo(isOffered)
            assertWithMessage(code).that(HelpTopic.ASK in HelpTopic.shownIn(code)).isEqualTo(isOffered)
            assertWithMessage(code).that(sectionsIn(code).any { SECTIONS_OF_FEATURES[it.first] == Feature.QUESTIONS }).isEqualTo(isOffered)
            assertWithMessage(code).that(WhatsNew.V0_8_0.pointsOfFeatures.getValue(Feature.QUESTIONS) in WhatsNew.V0_8_0.morePointsIn(code)).isEqualTo(isOffered)
        }
    }

    private companion object {
        const val WAY_IN = "Ask"
        val OFFERED = setOf("en", "pt", "id", "bn", "zh", "ru")
    }
}

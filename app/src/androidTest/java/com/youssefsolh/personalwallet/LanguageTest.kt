package com.youssefsolh.personalwallet

import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import java.util.Locale
import android.content.res.Configuration
import android.widget.TextView
import android.widget.FrameLayout
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The language chosen in the app is used at once, on Android versions with and without a setting for it. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LanguageTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun choose(language: AppLanguage?) = rebuildScreen(TIMEOUT_MS) {
        AppLanguage.choose(InstrumentationRegistry.getInstrumentation().targetContext, language)
    }

    @After
    fun followDeviceAgain() {
        if (AppLanguage.current() != null) choose(null)
    }

    @Test
    fun choosingALanguageChangesTheAppAndCanBeTakenBack() {
        val english = screenIn("en")
        val arabic = screenIn("ar")
        rule.waitFor(english, TIMEOUT_MS)
        val country = Locale.getDefault().country

        choose(AppLanguage.ARABIC)
        rule.waitFor(arabic, TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.ARABIC)
        // Amounts and dates go by the default locale, and the widget finds the language by itself
        assertThat(Locale.getDefault().language).isEqualTo("ar")
        assertThat(Locale.getDefault().country).isEqualTo(country)
        rule.waitUntil(TIMEOUT_MS) { widgetTitle() == "إجمالي الرصيد" }

        choose(AppLanguage.INDONESIAN)
        rule.waitUntilGone(arabic, TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.INDONESIAN)

        choose(null)
        rule.waitFor(english, TIMEOUT_MS)
        assertThat(AppLanguage.current()).isNull()
    }

    /** The first screen, or Home when another test has set the app up before. The name of the app says nothing about the language. */
    private fun screenIn(language: String): SemanticsMatcher {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val texts = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
        return hasText(texts.getString(R.string.first_start_begin)) or hasText(texts.getString(R.string.nav_home))
    }

    private fun widgetTitle(): String {
        val context = rule.activity.applicationContext
        var title = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            title = BalanceWidgetViews.build(context, BalanceWidgetState.Locked)
                .apply(context, FrameLayout(context))
                .findViewById<TextView>(R.id.widget_title).text.toString()
        }
        return title
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}

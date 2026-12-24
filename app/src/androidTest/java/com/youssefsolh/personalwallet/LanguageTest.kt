package com.youssefsolh.personalwallet

import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import java.util.Locale
import android.widget.TextView
import android.widget.FrameLayout
import androidx.compose.ui.test.ExperimentalTestApi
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

    private fun choose(language: AppLanguage?) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync { AppLanguage.choose(instrumentation.targetContext, language) }
    }

    @After
    fun followDeviceAgain() = choose(null)

    @Test
    fun choosingALanguageChangesTheAppAndCanBeTakenBack() {
        // On the first screen, or on Home when another test has set the app up before
        val english = hasText("Personal Wallet")
        rule.waitUntilAtLeastOneExists(english, TIMEOUT_MS)
        val country = Locale.getDefault().country

        choose(AppLanguage.ARABIC)
        rule.waitUntilAtLeastOneExists(hasText("المحفظة الشخصية"), TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.ARABIC)
        // Amounts and dates go by the default locale, and the widget finds the language by itself
        assertThat(Locale.getDefault().language).isEqualTo("ar")
        assertThat(Locale.getDefault().country).isEqualTo(country)
        rule.waitUntil(TIMEOUT_MS) { widgetTitle() == "إجمالي الرصيد" }

        choose(AppLanguage.INDONESIAN)
        rule.waitUntilDoesNotExist(hasText("المحفظة الشخصية"), TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.INDONESIAN)

        choose(null)
        rule.waitUntilAtLeastOneExists(english, TIMEOUT_MS)
        assertThat(AppLanguage.current()).isNull()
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

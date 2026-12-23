package com.youssefsolh.personalwallet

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

    private fun choose(language: AppLanguage?) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync { AppLanguage.choose(language) }

    @After
    fun followDeviceAgain() = choose(null)

    @Test
    fun choosingALanguageChangesTheAppAndCanBeTakenBack() {
        // The sign-in screen, or Home when another test has signed in before
        val english = hasText("Personal Wallet")
        rule.waitUntilAtLeastOneExists(english, TIMEOUT_MS)

        choose(AppLanguage.ARABIC)
        rule.waitUntilAtLeastOneExists(hasText("المحفظة الشخصية"), TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.ARABIC)

        choose(AppLanguage.INDONESIAN)
        rule.waitUntilDoesNotExist(hasText("المحفظة الشخصية"), TIMEOUT_MS)
        assertThat(AppLanguage.current()).isEqualTo(AppLanguage.INDONESIAN)

        choose(null)
        rule.waitUntilAtLeastOneExists(english, TIMEOUT_MS)
        assertThat(AppLanguage.current()).isNull()
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}

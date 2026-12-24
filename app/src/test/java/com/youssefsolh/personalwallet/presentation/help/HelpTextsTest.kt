package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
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
}

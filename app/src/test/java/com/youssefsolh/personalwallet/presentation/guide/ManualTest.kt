package com.youssefsolh.personalwallet.presentation.guide

import android.content.Context
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ManualTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(@StringRes id: Int, names: IntArray): String =
        context.getString(id, *names.map(context::getString).toTypedArray())

    private fun index() = ManualIndex(
        chapters = ManualChapter.entries.associateWith { chapter ->
            listOf(context.getString(chapter.title)) + chapter.steps.map { text(it.text, it.names) }
        },
        questions = HelpTopic.entries.associateWith { listOf(context.getString(it.question), text(it.answer, it.names)) }
    )

    @Test
    fun `every question is in one chapter`() {
        assertThat(ManualChapter.entries.flatMap { it.questions }).containsExactlyElementsIn(HelpTopic.entries)
    }

    @Test
    fun `every tour can be started from the manual`() {
        assertThat(ManualChapter.entries.mapNotNull { it.tour }).containsExactlyElementsIn(GuideTour.entries)
    }

    @Test
    fun `steps name buttons and pages as the app does, in every language`() {
        AppLanguage.entries.forEach { language ->
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            val steps = ManualChapter.entries.flatMap { it.steps }.map { it.text to it.names } +
                GuideTour.entries.flatMap { it.steps }.flatMap { it.moves }.map { it.text to it.names }
            steps.forEach { (id, names) ->
                val step = text(id, names)
                names.forEach { name ->
                    assertWithMessage("${context.resources.getResourceEntryName(id)} in $language").that(step).contains(context.getString(name))
                }
            }
        }
    }

    @Test
    fun `the search finds chapters and questions by any of their words`() {
        val index = index()
        assertThat(index.find("fingerprint").chapters).containsExactly(ManualChapter.PRIVACY)
        assertThat(index.find("DEBIT card").questions).contains(HelpTopic.DEBIT_CARD)
        assertThat(index.find("new phone").questions).contains(HelpTopic.NEW_PHONE)
        assertThat(index.find("half a share").chapters).containsExactly(ManualChapter.GROUPS)
        assertThat(index.find("interest rate loan").questions).contains(HelpTopic.LOANS)
        assertThat(index.find("zebra").isEmpty).isTrue()
    }

    @Test
    fun `the search does not mind how Arabic letters are written`() {
        RuntimeEnvironment.setQualifiers("+ar")
        val word = context.getString(R.string.manual_backup_title).split(' ').first()
        assertThat(index().find(word.replace('أ', 'ا').replace('إ', 'ا')).chapters).contains(ManualChapter.BACKUP)
    }
}

package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Checks that need all texts of a language at once. */
@RunWith(RobolectricTestRunner::class)
class NamesInTextsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Someone who reads “Currencies” looks for exactly that word. */
    @Test
    fun `what stands in quotation marks is called that way in the app`() {
        inEveryLanguage { language, texts ->
            val names = texts.values.toSet()
            val unknown = texts.filterKeys { it != NAMES_OF_OTHERS }.flatMap { (id, text) ->
                QUOTED.findAll(text).map { it.groupValues[1] }
                    .filter { it !in names && it != FILE_TYPE }
                    .map { "$id: $it" }.toList()
            }
            assertWithMessage("Names in $language that nothing in the app has").that(unknown).isEmpty()
        }
    }

    @Test
    fun `a line never starts with a French punctuation mark`() {
        inEveryLanguage { language, texts ->
            if (language != AppLanguage.FRENCH) return@inEveryLanguage
            val loose = texts.filterValues { BREAKS_IN_FRENCH.containsMatchIn(it) }.keys
            assertThat(loose).isEmpty()
        }
    }

    private fun inEveryLanguage(check: (AppLanguage, Map<String, String>) -> Unit) = AppLanguage.entries.forEach { language ->
        RuntimeEnvironment.setQualifiers("+${language.tag}")
        val texts = R.string::class.java.fields.associate { it.name to context.getString(it.getInt(null)) } +
            R.array::class.java.fields.flatMap { field ->
                context.resources.getStringArray(field.getInt(null)).mapIndexed { i, text -> "${field.name}[$i]" to text }
            }
        assertThat(texts.size).isGreaterThan(900)
        check(language, texts)
    }

    private companion object {
        /** The words other apps and banks use. */
        const val NAMES_OF_OTHERS = "import_step_export"
        const val FILE_TYPE = "CSV"
        /** Without those that are filled in later. */
        val QUOTED = Regex("[“«]\u00a0?([^”»%]+?)\u00a0?[”»]")
        val BREAKS_IN_FRENCH = Regex(" [:?;!»]|« ")
    }
}

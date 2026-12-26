package com.youssefsolh.personalwallet.presentation.help

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Looks at the list the build has really made. */
@RunWith(RobolectricTestRunner::class)
class OpenSourceTest {

    private val list = runBlocking { OpenSourceReader(ApplicationProvider.getApplicationContext()).read() }

    private fun textsOf(name: String): String =
        list.software.filter { it.name == name }.flatMap { it.parts }.joinToString("\n") { list.textOf(it) }

    @Test
    fun `the app itself is under the GPL`() {
        assertThat(list.textOfAppLicense).contains("\n\nGNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007")
        assertThat(list.textOfAppLicense).contains("END OF TERMS AND CONDITIONS")
    }

    @Test
    fun `above the GPL stands the permission that the README adds to it, word for word`() {
        fun String.words() = replace(Regex("\\s+"), " ").trim()
        val permission = File("../README.md").readLines().filter { it.startsWith(">") }
            .joinToString(" ") { it.removePrefix(">").trim().removeSurrounding("**") }
        assertThat(permission).contains("grant you additional permission")
        assertThat(list.textOfAppLicense.substringBefore("GNU GENERAL PUBLIC LICENSE").words()).contains(permission.words())
    }

    @Test
    fun `lines end where a sentence or an item ends, not where a page was full`() {
        assertThat(list.textOfAppLicense).contains("any conditions added under section 7.  This requirement modifies")
        assertThat(list.textOfAppLicense).contains("\n\na) The work must carry prominent notices")
        assertThat(textsOf("SQLCipher for Android")).contains("the following disclaimer.\n* Redistributions in binary form")
    }

    /** The paragraphs of all licences lie in one list, and each text is put together from it. */
    @Test
    fun `a licence is whole and in order`() {
        val apache = textsOf("Kotlin Stdlib")
        val places = (1..9).map { apache.indexOf("\n$it. ") } + apache.indexOf("END OF TERMS AND CONDITIONS")
        assertThat(places).doesNotContain(-1)
        assertThat(places).isInStrictOrder()
    }

    @Test
    fun `every entry has a licence and its text, and can be told apart from the others`() {
        assertThat(list.software.size).isAtLeast(50)
        list.software.forEach { software ->
            assertWithMessage(software.id).that(software.licenses).isNotEmpty()
            assertWithMessage(software.id).that(software.parts).isNotEmpty()
            software.parts.forEach { assertWithMessage(software.id).that(list.textOf(it).length).isAtLeast(50) }
        }
        assertThat(list.software.map { it.id }).containsNoDuplicates()
    }

    @Test
    fun `the encryption library comes with its notice, and with what is inside of it`() {
        assertThat(textsOf("SQLCipher for Android")).contains("ZETETIC LLC")
        assertThat(textsOf("SQLCipher for Android")).contains("Redistributions in binary form must reproduce the above copyright notice")
        assertThat(textsOf("SQLite")).contains("The author disclaims copyright to this source code")
        // Which of the two it is depends on the version
        assertThat(textsOf("OpenSSL") + textsOf("LibTomCrypt")).containsMatch("The OpenSSL Project|The LibTom license")
    }

    @Test
    fun `the libraries this app is built with are there`() {
        val sources = list.software.map { it.source }
        assertThat(sources).containsAtLeast(
            "androidx.core:core", "org.jetbrains.kotlin:kotlin-stdlib", "com.google.dagger:hilt-android",
            "net.zetetic:sqlcipher-android"
        )
        assertThat(textsOf("Kotlin Stdlib")).startsWith("Apache License\nVersion 2.0, January 2004")
    }
}

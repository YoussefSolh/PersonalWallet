package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.LocaleRule
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class PersonNamesTest {

    @get:Rule
    val locale = LocaleRule()

    private fun assertSame(vararg names: String) =
        names.forEach { assertWithMessage("'$it'").that(personKey(it)).isEqualTo(personKey(names.first())) }

    private fun assertDifferent(vararg names: String) =
        assertThat(names.map(::personKey).toSet()).hasSize(names.size)

    @Test
    fun `spaces and upper case make no other person`() {
        assertSame("Sam", " sam", "SAM ", "sAm")
        assertSame("Anna Karenina", "anna  karenina", "Anna\u00A0Karenina", "ANNA\tKARENINA", "Anna\u3000Karenina\n")
        assertSame("Дмитрий", "ДМИТРИЙ", " дмитрий ")
        assertSame("Νίκος", "ΝΊΚΟΣ", "νίκος")
        // The Turkish capital of i has a dot
        assertSame("İbrahim", "ibrahim", "IBRAHIM")
    }

    @Test
    fun `it does not matter how a letter is stored`() {
        assertSame("José", "Jose\u0301", "JOSE\u0301")
        assertSame("Nguyễn", "Nguye\u0302\u0303n")
        assertSame("آدم", "ا\u0653دم")
        // A keyboard for Chinese has wide letters as well, and old files have joined ones
        assertSame("Tom", "Ｔｏｍ")
        assertSame("Sofia", "So\uFB01a")
        assertSame("أحمد", "\uFE83\uFEA3\uFEE4\uFEAA")
    }

    @Test
    fun `invisible marks from a chat do not count`() {
        assertSame("أحمد", "\u200Fأحمد", "\u202Bأحمد\u202C", "\u2068أحمد\u2069")
        assertSame("Sam", "\u200ESam", "Sa\u200Bm", "\uFEFFSam")
        // Flags are told apart by characters that can't be seen on their own
        assertDifferent("\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F", "\uD83C\uDFF4")
    }

    @Test
    fun `two people are never thrown together`() {
        assertDifferent("Anna", "Anna K.", "Anna K", "Ann", "Anne")
        assertDifferent("José", "Jose")
        assertDifferent("Weiß", "Weiss")
        assertDifferent("Müller", "Mueller", "Muller")
        assertDifferent("أحمد", "احمد", "محمد")
        assertDifferent("Sam 1", "Sam 2", "Sam")
        assertDifferent("O'Brien", "O’Brien", "OBrien")
        assertDifferent("Hoa", "Hòa", "Hoà")
        assertDifferent("Анна", "Aнна")
        assertDifferent("\uD83D\uDC69", "\uD83D\uDC68")
    }

    @Test
    fun `the language of the phone does not matter`() {
        val before = listOf("IAN", "Ian", "ian", "İrem", "irem").map(::personKey)
        Locale.setDefault(Locale.forLanguageTag("tr"))
        assertThat(listOf("IAN", "Ian", "ian", "İrem", "irem").map(::personKey)).isEqualTo(before)
        assertSame("IAN", "ian")
    }

    @Test
    fun `a name is kept as it was typed, only the spaces are tidied`() {
        assertThat(tidyName("  Anna   de\u00A0Vries ")).isEqualTo("Anna de Vries")
        assertThat(tidyName("josé")).isEqualTo("josé")
        // A family of three is one picture, held together by characters nobody sees
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        assertThat(tidyName(" $family")).isEqualTo(family)
        assertThat(tidyName(" \t")).isEmpty()
    }

    private val known = listOf("Samira", "Anna Berg", "Berta", "Umberto", "José", "Sam")

    @Test
    fun `names that begin with what is typed come first`() {
        assertThat(suggestNames(known, "ber")).containsExactly("Berta", "Anna Berg", "Umberto").inOrder()
        assertThat(suggestNames(known, "SAM")).containsExactly("Samira", "Sam").inOrder()
        assertThat(suggestNames(known, "jose")).containsExactly("José")
        assertThat(suggestNames(known, "x")).isEmpty()
    }

    @Test
    fun `without a letter it is the first ones, and what is there already is left out`() {
        assertThat(suggestNames(known, " ", count = 3)).containsExactly("Samira", "Anna Berg", "Berta").inOrder()
        assertThat(suggestNames(known, "Sam")).containsExactly("Samira")
        // Another way to write it is still offered, so that the list has one
        assertThat(suggestNames(known, "berta")).containsExactly("Berta")
        assertThat(suggestNames(emptyList(), "")).isEmpty()
    }
}

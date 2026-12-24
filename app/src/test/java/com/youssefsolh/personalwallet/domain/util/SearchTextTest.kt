package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchTextTest {

    private fun same(one: String, other: String) = assertThat(one.forSearch()).isEqualTo(other.forSearch())

    @Test
    fun `capitals and accents make no difference, in any alphabet`() {
        same("Café", "CAFE")
        same("El Niño", "el nino")
        same("KAFFEE GROß", "kaffee gross")
        same("КОФЕ", "кофе")
        same("Ёлка", "елка")
        same("ΚΑΦΈΣ", "καφές")
        same("İSTANBUL", "istanbul")
        same("  Lunch ", "lunch")
    }

    @Test
    fun `Arabic letters that are written in more than one way are the same`() {
        same("أحمد", "احمد")
        same("قهوة", "قهوه")
        same("مستشفى", "مستشفي")
        same("مُدَرِّس", "مدرس")
        same("شـــاي", "شاي")
    }

    @Test
    fun `vowel signs that make another word stay`() {
        assertThat("कल".forSearch()).isNotEqualTo("कुल".forSearch())
        assertThat("চা".forSearch()).isNotEqualTo("চ".forSearch())
        // The same letter, typed as one character and as two
        same("\u095E", "\u092B\u093C")
    }
}

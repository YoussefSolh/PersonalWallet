package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebitCard
import java.time.LocalDate
import org.junit.Test

class CardExpiryTest {

    @Test
    fun `the date is read in every way it is written`() {
        for (text in listOf("11/28", "11/2028", "1128", "112028", " 11 / 28 ", "11-28", "11.28", "11 28", "١١/٢٨")) {
            assertThat(text to CardExpiry.parse(text)).isEqualTo(text to 202811)
        }
        assertThat(CardExpiry.parse("3/27")).isEqualTo(202703)
        for (text in listOf("", "13/28", "0/28", "11", "11/8", "28/11/2028", "soon", "11/3028")) assertThat(CardExpiry.parse(text)).isNull()
        assertThat(CardExpiry.toText(202703)).isEqualTo("03/27")
    }

    @Test
    fun `a card can be used until the last day of its month`() {
        fun lastDay(expiry: Int?) = DebitCard("c", "w", "Visa", expiry).lastDay?.let { LocalDate.ofEpochDay(it).toString() }
        assertThat(lastDay(202811)).isEqualTo("2028-11-30")
        assertThat(lastDay(202812)).isEqualTo("2028-12-31")
        assertThat(lastDay(202802)).isEqualTo("2028-02-29")
        assertThat(lastDay(null)).isNull()
    }
}

package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** What happens to words that nobody has listed. */
class QuestionReaderTest {

    private fun read(question: String, language: String = "en") = QuestionFile(HEADER.replace("@language en", "@language $language").lines()).read(question)

    @Test
    fun `an unknown word is looked for only where a thing can stand`() {
        assertThat(read("How much did I spend on zorbing this year?")).isEqualTo("sum words=\"zorbing\" when=2026-01-01..2026-12-31")
        assertThat(read("How much did I pay Zorbix?")).isEqualTo("sum words=\"Zorbix\"")
        for (question in listOf("How much zorbing did I spend this year?", "How much did I zorb this year?", "Zorbly how much did I spend on food?", "How much did I zorbishly spend?")) {
            assertWithMessage(question).that(read(question)).isEqualTo(QuestionFile.NONE)
        }
    }

    @Test
    fun `a small typing error is corrected, and a name is not changed into another word`() {
        assertThat(read("How mcuh did I spned on food this month?")).isEqualTo("sum category=food when=2026-10-01..2026-10-31")
        assertThat(Spelling.correct("medico", listOf("medio", "medica"))).isNotEqualTo("medio")
        assertThat(Spelling.correct("form", listOf("from", "for"))).isEqualTo("from")
        assertThat(Spelling.correct("cat", listOf("act", "car"))).isNull()
        assertThat(Spelling.correct("spendings", listOf("spending", "spendinga"))).isNull()
    }

    @Test
    fun `entries that are to be shown are no sum`() {
        assertThat(read("Show me my expenses of last month")).isEqualTo(QuestionFile.NONE)
        assertThat(read("Show me how much I spent last month")).isEqualTo("sum when=2026-09-01..2026-09-30")
    }

    @Test
    fun `a year in a name is no period`() {
        assertThat(read("How much did I spend on Rome 2025?")).isEqualTo("sum tag=\"Rome 2025\"")
        assertThat(read("How much did I spend on Rome?")).isEqualTo("sum tag=\"Rome 2025\"")
    }

    private companion object {
        val HEADER = """
            @language en
            @now 2026-10-15T19:40
            @wallet cash EUR Cash
            @category food Food
            @tag Rome 2025
        """.trimIndent()
    }
}

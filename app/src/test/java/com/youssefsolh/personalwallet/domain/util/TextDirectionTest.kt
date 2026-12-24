package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.text.Bidi

/** Lines with words in both directions, in the order in which they are seen. */
class TextDirectionTest {

    /** As MoneyStyle writes it in Arabic. */
    private val amount = "\u2067\u2066٤٠٫٠٠\u2069\u00A0\u2068$\u2069\u2069"

    private fun levels(line: String): List<Int> =
        Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).let { bidi -> line.indices.map(bidi::getLevelAt) }

    /** What is seen, sign by sign from left to right. */
    private fun seen(line: String): String {
        val signs = Array<Any>(line.length) { line[it] }
        Bidi.reorderVisually(ByteArray(line.length) { levels(line)[it].toByte() }, 0, signs, 0, signs.size)
        return signs.joinToString("").filterNot(MoneyStyle::isInvisible)
    }

    @Test
    fun `behind a date an amount is seen as it is alone`() {
        val line = RIGHT_TO_LEFT_MARK + "سدد في ٢٠٢٥/١٢/٠٩: $amount".withMarksForIsolates(rightToLeft = true)
        assertThat(seen(line)).isEqualTo("$\u00A0٤٠٫٠٠ :٢٠٢٥/١٢/٠٩ يف ددس")
        // With more than one direction inside another Android mixes them up
        assertThat(levels(line).max()).isEqualTo(2)
    }

    @Test
    fun `two amounts in a line keep their places`() {
        val line = RIGHT_TO_LEFT_MARK + "الفرق بين $amount و$amount".withMarksForIsolates(rightToLeft = true)
        assertThat(seen(line)).isEqualTo("$\u00A0٤٠٫٠٠و $\u00A0٤٠٫٠٠ نيب قرفلا")
        assertThat(levels(line).max()).isEqualTo(2)
    }

    @Test
    fun `a name keeps its brackets, whatever direction the line has`() {
        val arabic = RIGHT_TO_LEFT_MARK + "على \u2068Sam (work)\u2069: $amount".withMarksForIsolates(rightToLeft = true)
        assertThat(seen(arabic)).isEqualTo("$\u00A0٤٠٫٠٠ :Sam (work) ىلع")

        val english = LEFT_TO_RIGHT_MARK + "Lent to \u2068سامي (عمل)\u2069: $5.00".withMarksForIsolates(rightToLeft = false)
        // Seen from the right it begins with the name. The brackets are drawn the other way round there
        assertThat(seen(english)).isEqualTo("Lent to )لمع( يماس: $5.00")
    }

    @Test
    fun `a symbol with letters keeps its own order`() {
        val dollars = "\u2067\u2066٤٠٫٠٠\u2069\u00A0\u2068US$\u2069\u2069"
        assertThat(seen(RIGHT_TO_LEFT_MARK + dollars.withMarksForIsolates(rightToLeft = true))).isEqualTo("US$\u00A0٤٠٫٠٠")
        val pounds = "\u2067\u2066٤٠٫٠٠\u2069\u00A0\u2068ج.م\u2069\u2069"
        assertThat(seen(RIGHT_TO_LEFT_MARK + pounds.withMarksForIsolates(rightToLeft = true))).isEqualTo("م.ج\u00A0٤٠٫٠٠")
    }

    @Test
    fun `without isolates nothing is added, and no mark comes twice in a row`() {
        assertThat("Lent to Sam: $5.00".withMarksForIsolates(rightToLeft = false)).isEqualTo("Lent to Sam: $5.00")
        assertThat(amount.withMarksForIsolates(rightToLeft = true))
            .isEqualTo("\u200F\u200E٤٠٫٠٠\u200E\u200F\u00A0\u200F$\u200F")
    }

    @Test
    fun `an end without a beginning is left out`() {
        assertThat("a\u2069b".withMarksForIsolates(rightToLeft = false)).isEqualTo("a\u200Eb")
    }

    @Test
    fun `isolates are no letters`() {
        assertThat("\u2066a\u2067\u2068\u2069\u200E1$".none { it.isRightToLeft() }).isTrue()
        assertThat("جא".all { it.isRightToLeft() }).isTrue()
    }
}

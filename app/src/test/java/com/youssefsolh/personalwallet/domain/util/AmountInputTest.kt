package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** Someone typing: each key goes into the field where the cursor is, as a keyboard does it. */
class AmountInputTest {

    private val english = MoneyStyle(decimalSeparator = '.', groupingSeparator = ',')
    private val german = MoneyStyle(decimalSeparator = ',', groupingSeparator = '.', symbolFirst = false)
    private val french = MoneyStyle(decimalSeparator = ',', groupingSeparator = '\u202F', symbolFirst = false)
    private val indian = MoneyStyle(decimalSeparator = '.', groupingSeparator = ',', otherGroups = 2)
    private val arabic = MoneyStyle(decimalSeparator = '\u066B', groupingSeparator = '\u066C', zero = '\u0660', rightToLeft = true)

    private class Field(private val input: AmountInput, private val style: MoneyStyle, text: String = "") {
        var state = AmountInput.State(text)
            private set

        /** What the user sees, with "|" for the cursor. */
        val shown: String
            get() = style.show(state.text).let { it.text.substring(0, it.toShown(state.cursor)) + "|" + it.text.substring(it.toShown(state.cursor)) }

        fun type(keys: String) = apply { keys.forEach { insert(it.toString()) } }

        fun insert(text: String) = apply { replace(state.cursor, state.cursor, text) }

        fun replace(from: Int, to: Int, text: String) = apply {
            state = input.change(state, state.text.replaceRange(from, to, text), from + text.length)
        }

        fun backspace(times: Int = 1) = apply {
            repeat(times) { if (state.cursor > 0) replace(state.cursor - 1, state.cursor, "") }
        }

        /** Puts the cursor behind the first [digits] characters of the plain text. */
        fun cursorAt(digits: Int) = apply { state = state.copy(cursor = digits) }
    }

    private fun field(decimals: Int? = 2, style: MoneyStyle = english, text: String = "", allowNegative: Boolean = false) =
        Field(AmountInput(decimals, style, allowNegative), style, text)

    @Test
    fun `thousands separate themselves and the cursor stays behind the last digit`() {
        val field = field()
        val seen = "1234567.89".map { field.type(it.toString()).shown }
        assertThat(seen).containsExactly(
            "1|", "12|", "123|", "1,234|", "12,345|", "123,456|", "1,234,567|", "1,234,567.|", "1,234,567.8|", "1,234,567.89|"
        ).inOrder()
        assertThat(field.state.text).isEqualTo("1234567.89")
        assertThat(field(style = indian).type("1234567").shown).isEqualTo("12,34,567|")
        assertThat(field(style = arabic).type("1234.5").shown).isEqualTo("١٬٢٣٤٫٥|")
    }

    @Test
    fun `whoever types separators gets what they mean`() {
        val typed = listOf(
            // decimals, style, keys, plain text
            Case(2, english, "1,500", "1500"),
            Case(2, english, "1.500", "1500"),
            Case(2, english, "1,234,567", "1234567"),
            Case(2, english, "1,234,567.89", "1234567.89"),
            Case(2, english, "1.234.567,89", "1234567.89"),
            Case(2, english, "1.234,50", "1234.50"),
            Case(2, english, "12,5", "12.5"),
            Case(2, english, "0,50", "0.50"),
            Case(2, english, ".5", ".5"),
            Case(2, english, "0.505", "0.505"),
            Case(2, english, "1234.567", "1234.567"),
            Case(2, english, "1 500", "1500"),
            Case(2, german, "1.234,50", "1234.50"),
            Case(2, german, "1.234.567,8", "1234567.8"),
            Case(2, german, "1,234.50", "1234.50"),
            Case(2, german, "12.5", "12.5"),
            Case(2, french, "1.500", "1500"),
            Case(2, indian, "12,34,567", "1234567"),
            Case(2, indian, "1,00,000.50", "100000.50"),
            Case(0, german, "50.000", "50000"),
            Case(0, german, "1.250.000", "1250000"),
            Case(3, english, "1.500", "1.500"),
            Case(3, english, "1,500", "1500"),
            Case(3, english, "1,500.250", "1500.250"),
            Case(3, english, "1,234,567", "1234567"),
            Case(3, german, "1,500", "1.500"),
            Case(3, german, "1.500", "1500"),
            Case(3, french, "1.500", "1.500"),
            Case(3, french, "1.500,250", "1500.250"),
            Case(3, arabic, "\u0661\u066B\u0665\u0660\u0660", "1.500"),
            Case(3, arabic, "\u0661\u066C\u0665\u0660\u0660", "1500"),
            Case(3, arabic, "1.500", "1.500"),
            Case(2, arabic, "\u0661\u066B\u0665\u0660\u0660", "1.500"),
            // Exchange rates
            Case(null, english, "0.925", "0.925"),
            Case(null, english, "1.08655", "1.08655"),
            Case(null, english, "89,500", "89500"),
            Case(null, german, "0,925", "0.925"),
            Case(null, german, "89.500,25", "89500.25")
        )
        for (case in typed) {
            assertWithMessage("${case.keys} with ${case.decimals} decimals in ${case.style}")
                .that(field(case.decimals, case.style).type(case.keys).state.text).isEqualTo(case.plain)
        }
    }

    private class Case(val decimals: Int?, val style: MoneyStyle, val keys: String, val plain: String)

    @Test
    fun `what was understood is on the screen at every step`() {
        val dollars = field()
        assertThat("1.500,25".map { dollars.type(it.toString()).shown })
            .containsExactly("1|", "1.|", "1.5|", "1.50|", "1,500|", "1,500.|", "1,500.2|", "1,500.25|").inOrder()

        val dinars = field(3, german)
        assertThat("1.500,25".map { dinars.type(it.toString()).shown })
            .containsExactly("1|", "1,|", "1,5|", "1,50|", "1.500|", "1.500,|", "1.500,2|", "1.500,25|").inOrder()
    }

    @Test
    fun `deleting goes digit by digit, over the separators`() {
        val field = field(text = "1234.5")
        val seen = (1..7).map { field.backspace().shown }
        assertThat(seen).containsExactly("1,234.|", "1,234|", "123|", "12|", "1|", "|", "|").inOrder()
    }

    @Test
    fun `digits can be typed and deleted in the middle`() {
        assertThat(field(text = "1234567").cursorAt(1).type("9").shown).isEqualTo("19|,234,567")
        assertThat(field(text = "1234567").cursorAt(4).backspace().shown).isEqualTo("123|,567")
        assertThat(field(text = "1234567").cursorAt(4).backspace(2).type("88").shown).isEqualTo("1,288|,567")
        assertThat(field(text = "84.30").cursorAt(4).type("5").state.text).isEqualTo("84.350")
        // Taking the separator away makes one number of the digits
        assertThat(field(text = "12.50").cursorAt(3).backspace().shown).isEqualTo("1,2|50")
    }

    @Test
    fun `a separator in the middle is for decimals, or is there already`() {
        assertThat(field(text = "1250").cursorAt(2).type(".").shown).isEqualTo("12.|50")
        assertThat(field(text = "1250").cursorAt(2).type(",").shown).isEqualTo("12.|50")
        assertThat(field(text = "1500").cursorAt(1).type(",").shown).isEqualTo("1|,500")
        assertThat(field(text = "12.50").cursorAt(2).type(".").shown).isEqualTo("12.|50")
        assertThat(field(text = "12.50").type(".").shown).isEqualTo("12.50|")
        // One digit too many is not a reason to turn cents into thousands
        assertThat(field(text = "84.30").type("5").state.text).isEqualTo("84.305")
    }

    @Test
    fun `a selection is replaced`() {
        assertThat(field(text = "1234.50").replace(0, 7, "9").shown).isEqualTo("9|")
        assertThat(field(text = "1234.50").replace(1, 3, "").shown).isEqualTo("1|4.50")
        assertThat(field(text = "1234.50").replace(1, 3, "0").shown).isEqualTo("10|4.50")
    }

    @Test
    fun `pasted text is read as a whole`() {
        val pasted = mapOf(
            "1,500.00" to "1500.00", "1.500,00" to "1500.00", "EGP 1,500" to "1500", "\u2067\u2066٨٤٫٣٠\u2069\u00A0\u2068ج.م\u2069\u2069" to "84.30",
            "12,34,567" to "1234567", "-$84.30" to "84.30", "12.3456" to "12.3456"
        )
        for ((text, plain) in pasted) assertWithMessage(text).that(field().insert(text).state.text).isEqualTo(plain)
        // In place of everything that was there
        assertThat(field(text = "99.50").replace(0, 5, "1,500.25").shown).isEqualTo("1,500.25|")
    }

    @Test
    fun `text pasted into a number goes where it fits`() {
        assertThat(field(text = "17").cursorAt(1).insert("234").shown).isEqualTo("12,34|7")
        assertThat(field(text = "1").insert("2,500").shown).isEqualTo("12,500|")
        assertThat(field(text = "1").insert("2.50").shown).isEqualTo("12.50|")
        // A second decimal separator, or decimals in the middle, have no place
        assertThat(field(text = "1.5").insert("2.50").state.text).isEqualTo("1.5")
        assertThat(field(text = "17").cursorAt(1).insert("2.50").state.text).isEqualTo("17")
        assertThat(field(text = "17").insert("abc").state.text).isEqualTo("17")
    }

    @Test
    fun `what holds no number stays, so that the message makes sense, until something else is typed`() {
        val field = field().insert("abc")
        assertThat(field.state.text).isEqualTo("abc")
        assertThat(MoneyParser.parsePlain(field.state.text, 2)).isEqualTo(MoneyParser.Result.Error(MoneyParser.Reason.INVALID))
        assertThat(field.replace(0, 3, "5").state.text).isEqualTo("5")
        assertThat(field().insert("12 or 13").state.text).isEqualTo("12 or 13")
    }

    @Test
    fun `other keys do nothing`() {
        assertThat(field().type("1a2 b3*").state.text).isEqualTo("123")
        assertThat(field(text = "12").type("-").state.text).isEqualTo("12")
    }

    @Test
    fun `the minus goes in front, where negative amounts are allowed`() {
        assertThat(field(allowNegative = true).type("-1234").shown).isEqualTo("-1,234|")
        assertThat(field(allowNegative = true, text = "12").type("-").shown).isEqualTo("-12|")
        assertThat(field(allowNegative = true).insert("\u22121.500,50").state.text).isEqualTo("-1500.50")
        assertThat(field(allowNegative = true).type("-1.500").state.text).isEqualTo("-1500")
    }

    @Test
    fun `the digits of any keyboard end up as the same text`() {
        for (keys in listOf("1234.5", "١٢٣٤٫٥", "۱۲۳۴٫۵", "१२३४.५", "১২৩৪.৫")) {
            assertWithMessage(keys).that(field(style = arabic).type(keys).state.text).isEqualTo("1234.5")
        }
    }
}

package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.NOW
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.utc
import com.youssefsolh.personalwallet.domain.model.Currency
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class OpenedFileTest {

    private val currencies = listOf(
        Currency(code = "EGP", name = "Egyptian Pound", symbol = "E£", isDefault = true),
        Currency(code = "USD", name = "US Dollar", symbol = "US$", exchangeRateToDefault = BigDecimal("0.02"))
    )

    private fun open(text: String) = OpenedFile.open(text.trimIndent().toByteArray(), null, currencies, NOW, utc, Locale.UK)

    @Test
    fun `the first rows as they are written and as they are read`() {
        val file = open("Date,Text,Amount,\n03/04/2026,,\"-1,500\",x\n04/04/2026,Tea,\"-2,000\",\nTotal,,\"-3,500\",\n")
        val reading = file.findReading()
        val sample = file.sample(reading)
        assertThat(sample.columnNames).containsExactly("Date", "Text", "Amount", "").inOrder()
        assertThat(sample.rows).hasSize(3)
        assertThat(sample.examples).containsExactly("03/04/2026", "Tea", "-1,500", "x").inOrder()
        assertThat(sample.results.map { it.line to (it.entry?.let(ImportSamples::line) ?: it.problem?.problem.toString()) }).containsExactly(
            2 to "2026-04-03 EXPENSE 1500 EGP", 3 to "2026-04-04 EXPENSE 2000 EGP | Tea", 4 to "BAD_DATE"
        ).inOrder()
        assertThat(sample.unknownTypes).isEmpty()
    }

    @Test
    fun `what can mean two things comes with both meanings`() {
        val sample = open("Date,Text,Amount\n03/03/2026,Tea,\"1,500\"\n03/04/2026,Tea,\"2,000\"\n").let { it.sample(it.findReading()) }
        assertThat(sample.dates?.text).isEqualTo("03/04/2026")
        assertThat(sample.dates?.meanings?.map { it.first }).containsExactly(DateOrder.DAY_FIRST, DateOrder.MONTH_FIRST).inOrder()
        assertThat(sample.amounts?.text).isEqualTo("1,500")
        assertThat(sample.amounts?.meanings?.map { it.first to it.second.toPlainString() }).containsExactly('.' to "1500", ',' to "1.500").inOrder()

        val clear = open("Date,Text,Amount\n13/03/2026,Tea,1.50\n").let { it.sample(it.findReading()) }
        assertThat(clear.dates).isNull()
        assertThat(clear.amounts).isNull()
    }

    @Test
    fun `unknown words matter only when nothing else tells the direction`() {
        val columns = mapOf(ImportField.DATE to 0, ImportField.AMOUNT to 1, ImportField.TYPE to 2)
        fun words(text: String) = open(text).let { it.sample(it.withColumns(it.findReading(), columns)).unknownTypes }
        assertThat(words("Date,Amount,S/H\n13/03/2026,1,S\n14/03/2026,1,H\n15/03/2026,1,Income\n")).containsExactly("S", "H").inOrder()
        assertThat(words("Date,Amount,S/H\n13/03/2026,1,S\n14/03/2026,-1,H\n")).isEmpty()
    }

    @Test
    fun `without a date and an amount there are no results`() {
        val file = open("Name,Colour\nApple,red\nPear,green\n")
        val sample = file.sample(file.findReading())
        assertThat(sample.results).isEmpty()
        // Nothing tells the names from the rest here
        assertThat(sample.rows).hasSize(3)
    }

    @Test
    fun `without any currency in the app it is the one of the country`() {
        fun currency(locale: Locale) =
            OpenedFile.open("Date,Amount\n13/03/2026,1\n".toByteArray(), null, emptyList(), NOW, utc, locale).findReading().let { it.currency to it.isCurrencyKnown }
        assertThat(currency(Locale.forLanguageTag("ar-EG"))).isEqualTo("EGP" to false)
        assertThat(currency(Locale.FRENCH)).isEqualTo("USD" to false)
    }

    @Test
    fun `too many rows are refused with a message`() {
        val text = "Date,Amount\n" + "13/03/2026,1\n".repeat(ImportLimits.MAX_ROWS + 1)
        val file = OpenedFile.open(text.toByteArray(), null, currencies, NOW, utc, Locale.UK)
        val failure = assertThrows(ImportException::class.java) { file.read(file.findReading()) }.failure
        assertThat(failure).isEqualTo(ImportFailure.TOO_MANY_ROWS)
    }

    @Test
    fun `reading can be stopped`() {
        val text = "Date,Amount\n" + "13/03/2026,1\n".repeat(20_000)
        val file = OpenedFile.open(text.toByteArray(), null, currencies, NOW, utc, Locale.UK)
        val steps = ArrayList<Float>()
        assertThrows(IllegalStateException::class.java) {
            file.read(file.findReading()) { step ->
                steps.add(step)
                check(step < 0.5f) { "stop" }
            }
        }
        assertThat(steps).isInOrder()
        assertThat(steps.last()).isAtLeast(0.5f)
        assertThat(steps.last()).isLessThan(0.7f)
    }
}

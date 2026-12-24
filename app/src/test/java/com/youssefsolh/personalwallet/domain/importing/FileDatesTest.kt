package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.NOW
import org.junit.Test
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

class FileDatesTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val cairo = TimeZone.getTimeZone("Africa/Cairo")

    private fun read(text: String, order: DateOrder = DateOrder.DAY_FIRST, time: String = "", zone: TimeZone = utc): String? =
        DateReader(order, NOW, zone).read(text, time)?.let {
            SimpleDateFormat(if (it.hasTime) "yyyy-MM-dd HH:mm:ss" else "yyyy-MM-dd", Locale.ROOT).apply { timeZone = zone }.format(Date(it.millis))
        }

    private fun order(vararg texts: String, locale: Locale = Locale.UK) = DateReader.findOrder(texts.asSequence(), NOW, locale)

    @Test
    fun `the three orders and all kinds of separators`() {
        assertThat(read("31/12/2026")).isEqualTo("2026-12-31")
        assertThat(read("31.12.26")).isEqualTo("2026-12-31")
        assertThat(read("1-2-2026")).isEqualTo("2026-02-01")
        assertThat(read("12/31/2026", DateOrder.MONTH_FIRST)).isEqualTo("2026-12-31")
        assertThat(read("2/1/26", DateOrder.MONTH_FIRST)).isEqualTo("2026-02-01")
        // A year with four digits is the year, whatever the order
        assertThat(read("2026-12-31")).isEqualTo("2026-12-31")
        assertThat(read("2026/12/31", DateOrder.MONTH_FIRST)).isEqualTo("2026-12-31")
        assertThat(read("26-12-31", DateOrder.YEAR_FIRST)).isEqualTo("2026-12-31")
        assertThat(read("20261231")).isEqualTo("2026-12-31")
        assertThat(read("20261231143005")).isEqualTo("2026-12-31 14:30:05")
        assertThat(read("31/12/68")).isEqualTo("1968-12-31")
    }

    @Test
    fun `digits of other scripts`() {
        assertThat(read("٣١/١٢/٢٠٢٦")).isEqualTo("2026-12-31")
        assertThat(read("۳۱/۱۲/۲۰۲۶")).isEqualTo("2026-12-31")
        assertThat(read("३१-१२-२०२६")).isEqualTo("2026-12-31")
        assertThat(read("৩১.১২.২০২৬")).isEqualTo("2026-12-31")
        assertThat(read("2026年3月15日")).isEqualTo("2026-03-15")
        // With the invisible marks that programs put around numbers in Arabic text
        assertThat(read("\u200F31\u200F/12\u200F/2026")).isEqualTo("2026-12-31")
    }

    @Test
    fun `months as words in the languages of the app`() {
        assertThat(read("15 Jan 2026")).isEqualTo("2026-01-15")
        assertThat(read("Jan 15, 2026")).isEqualTo("2026-01-15")
        assertThat(read("15-SEP-26")).isEqualTo("2026-09-15")
        assertThat(read("Thu, 15 January 2026")).isEqualTo("2026-01-15")
        assertThat(read("15 janv. 2026")).isEqualTo("2026-01-15")
        assertThat(read("1 août 2026")).isEqualTo("2026-08-01")
        assertThat(read("15 de enero de 2026")).isEqualTo("2026-01-15")
        assertThat(read("mar, 13 ene 2026")).isEqualTo("2026-01-13")
        assertThat(read("15 de março de 2026")).isEqualTo("2026-03-15")
        assertThat(read("15 января 2026 г.")).isEqualTo("2026-01-15")
        assertThat(read("15 يناير 2026")).isEqualTo("2026-01-15")
        assertThat(read("١٥ كانون الثاني ٢٠٢٦")).isEqualTo("2026-01-15")
        assertThat(read("15 जनवरी 2026")).isEqualTo("2026-01-15")
        assertThat(read("15 জানুয়ারি 2026")).isEqualTo("2026-01-15")
        assertThat(read("15 Agustus 2026")).isEqualTo("2026-08-15")
        assertThat(read("2026 Jan 15")).isEqualTo("2026-01-15")
    }

    @Test
    fun `every date the phone can write in ten languages is read`() {
        val random = Random(3)
        val tags = listOf("en-US", "en-GB", "zh-CN", "hi", "es", "ar", "ar-LB", "fr", "bn", "pt-BR", "ru", "in")
        for ((tag, style) in tags.flatMap { listOf(it to DateFormat.MEDIUM, it to DateFormat.LONG) }) {
            val format = DateFormat.getDateInstance(style, Locale.forLanguageTag(tag)).apply { timeZone = utc }
            repeat(60) {
                val day = GregorianCalendar(utc).apply { clear(); set(random.nextInt(2000, 2027), random.nextInt(12), random.nextInt(1, 29)) }
                val text = format.format(day.time)
                val order = if (tag == "en-US") DateOrder.MONTH_FIRST else DateOrder.DAY_FIRST
                assertThat("$tag $text = ${read(text, order)}")
                    .isEqualTo("$tag $text = %tY-%<tm-%<td".format(Locale.ROOT, day))
            }
        }
    }

    @Test
    fun `times of day, in the same column or in one of their own`() {
        assertThat(read("31/12/2026 14:30")).isEqualTo("2026-12-31 14:30:00")
        assertThat(read("22/09/2026 - 08:40 PM")).isEqualTo("2026-09-22 20:40:00")
        assertThat(read("7/12/2026 11:59PM", DateOrder.MONTH_FIRST)).isEqualTo("2026-07-12 23:59:00")
        assertThat(read("2026-08-03 20:51:39.478")).isEqualTo("2026-08-03 20:51:39")
        assertThat(read("31/12/2026 12:05 a. m.")).isEqualTo("2026-12-31 00:05:00")
        assertThat(read("31/12/2026 02:15 م")).isEqualTo("2026-12-31 14:15:00")
        assertThat(read("2026/12/31 下午2:15")).isEqualTo("2026-12-31 14:15:00")
        assertThat(read("31.12.2026 14.30")).isEqualTo("2026-12-31 14:30:00")
        assertThat(read("31/12/2026", time = "20:51")).isEqualTo("2026-12-31 20:51:00")
        // Something else behind the date does no harm
        assertThat(read("31/12/2026 (pending)")).isEqualTo("2026-12-31")
    }

    @Test
    fun `a time with its distance from UTC is another time here`() {
        assertThat(read("2026-01-15T23:30:00Z", zone = cairo)).isEqualTo("2026-01-16 01:30:00")
        assertThat(read("2026-01-15T14:30:00+01:00")).isEqualTo("2026-01-15 13:30:00")
        assertThat(read("2026-01-15T14:30:00.000-0330")).isEqualTo("2026-01-15 18:00:00")
        // Without it the time is the one of the phone, and a day stays the day
        assertThat(read("2026-01-15T14:30:00", zone = cairo)).isEqualTo("2026-01-15 14:30:00")
        assertThat(read("15/01/2026", zone = cairo)).isEqualTo("2026-01-15")
        val reader = DateReader(DateOrder.DAY_FIRST, NOW, cairo)
        val hour = GregorianCalendar(cairo).apply { timeInMillis = reader.read("15/01/2026")!!.millis }.get(Calendar.HOUR_OF_DAY)
        assertThat(hour).isEqualTo(12)
    }

    @Test
    fun `what is no date is refused`() {
        for (text in listOf(
            "", "x", "31/02/2026", "31/13/2026", "00/01/2026", "1/1/1", "12/2026", "Total", "12.50", "1,234.56", "31/12/20265", "2026-13-45",
            "99999999", "31/12", "15 Foo 2026", "/", "////", "1/2/3/4/5/6", "31/12/0000", "9".repeat(100), "-".repeat(50), "15 15 15 Jan"
        )) {
            assertThat(text to read(text)).isEqualTo(text to null)
        }
    }

    @Test
    fun `random text never breaks the reader`() {
        val random = Random(11)
        val pieces = listOf("1", "31", "2026", "/", "-", ".", " ", ":", "T", "Z", "jan", "PM", "+", "٣", "年", "\u200F", "😀", "é", "0", ",", "(", "9999")
        repeat(20_000) {
            val text = (0 until random.nextInt(0, 12)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            DateOrder.entries.forEach { read(text, it) }
            order(text, text)
        }
    }

    @Test
    fun `one day above twelve decides for all rows`() {
        assertThat(order("01/02/2026", "03/04/2026", "13/04/2026")!!.let { it.order to it.isSure }).isEqualTo(DateOrder.DAY_FIRST to true)
        assertThat(order("01/02/2026", "03/04/2026", "04/13/2026")!!.let { it.order to it.isSure }).isEqualTo(DateOrder.MONTH_FIRST to true)
        assertThat(order("2026-01-02", "2026-03-04")!!.isSure).isTrue()
        assertThat(order("2 Jan 2026", "3 Jan 2026")!!.isSure).isTrue()
        assertThat(order("23/12/29", "23/12/30", "24/01/31")!!.let { it.order to it.isSure }).isEqualTo(DateOrder.YEAR_FIRST to false)
    }

    @Test
    fun `without such a day the rows show which order is likely, and it has to be confirmed`() {
        // Day after day in January, or from month to month
        assertThat(order("01/01/2026", "02/01/2026", "03/01/2026", locale = Locale.US)!!.let { it.order to it.isSure })
            .isEqualTo(DateOrder.DAY_FIRST to false)
        assertThat(order("01/01/2026", "01/02/2026", "01/03/2026")!!.let { it.order to it.isSure }).isEqualTo(DateOrder.MONTH_FIRST to false)
        // One of them would lie ahead: today is the last day of 2026
        assertThat(order("05/01/2027", locale = Locale.UK)!!.order).isEqualTo(DateOrder.DAY_FIRST)
        // Nothing to go by but the country
        assertThat(order("03/04/2026", locale = Locale.US)!!.let { it.order to it.isSure }).isEqualTo(DateOrder.MONTH_FIRST to false)
        assertThat(order("03/04/2026", locale = Locale.FRANCE)!!.order).isEqualTo(DateOrder.DAY_FIRST)
        assertThat(order("03.04.2026", locale = Locale.US)!!.order).isEqualTo(DateOrder.DAY_FIRST)
    }

    @Test
    fun `a slip in one row of many does not count`() {
        val rows = (1..28).map { "%02d/03/2026".format(it) }
        assertThat(order(*(rows + rows + "03/30/2026").toTypedArray())!!.let { it.order to it.isSure }).isEqualTo(DateOrder.DAY_FIRST to true)
        assertThat(order("Total", "", "x")).isNull()
        assertThat(order("99999999")).isNull()
    }

    @Test
    fun `any order is found again from the rows alone`() {
        val random = Random(5)
        val patterns = mapOf(
            "dd/MM/yyyy" to DateOrder.DAY_FIRST, "MM/dd/yyyy" to DateOrder.MONTH_FIRST, "d-M-yy" to DateOrder.DAY_FIRST,
            "M/d/yy" to DateOrder.MONTH_FIRST, "yy/MM/dd" to DateOrder.YEAR_FIRST
        )
        repeat(100) {
            val (pattern, order) = patterns.entries.toList()[it % patterns.size]
            val format = SimpleDateFormat(pattern, Locale.ROOT).apply { timeZone = utc }
            val start = NOW - random.nextLong(2_000L * 86_400_000)
            val days = (0 until 60).map { row -> start - row * 86_400_000L }
            val texts = days.map { day -> format.format(Date(day)) }
            val guess = DateReader.findOrder(texts.asSequence(), NOW, Locale.UK)!!
            assertThat("$pattern ${guess.order}").isEqualTo("$pattern $order")
            assertThat(read(texts.first(), guess.order)).isEqualTo(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = utc }.format(Date(days.first())))
        }
    }
}

package com.youssefsolh.personalwallet.domain.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.importing.TranslatedCategoryNames
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.charset.Charset
import java.text.DateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/**
 * Reading files on a real Android. The other tests run on desktop Java, which brings character
 * sets, names of months and a search for patterns of its own.
 */
@RunWith(AndroidJUnit4::class)
class ImportOnDeviceTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val now = GregorianCalendar(utc).apply { clear(); set(2026, Calendar.DECEMBER, 31) }.timeInMillis
    private val dollar = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)

    private fun read(text: String, charset: Charset = Charsets.UTF_8): FileContent {
        val file = OpenedFile.open(text.toByteArray(charset), null, listOf(dollar), now, utc, Locale.US)
        return file.read(file.findReading())
    }

    private fun lines(content: FileContent) = content.entries.map { entry ->
        listOfNotNull(entry.kind.name, entry.amount.toPlainString(), entry.wallet.name, entry.toWallet?.name, entry.description).joinToString(" ").trim()
    }

    @Test
    fun oldCharacterSetsAreRead() {
        val files = mapOf(
            "windows-1252" to "Date;Libellé;Montant\n13/02/2026;Café de la gare à Sète;-4,50\n",
            "windows-1256" to "التاريخ,الوصف,المبلغ\n13/02/2026,فاتورة الكهرباء والماء,-150\n",
            "windows-1251" to "Дата;Описание;Сумма\n13.02.2026;Продукты в магазине;-150\n",
            "GB18030" to "日期,摘要,金额\n2026-02-13,超市购物,-86\n2026-02-14,工资收入,9000\n",
            "UTF-16LE" to "Date,Description,Amount\n13/02/2026,Tea,-5\n"
        )
        for ((charset, text) in files) {
            assertThat(FileText.decode(text.toByteArray(Charset.forName(charset)))).isEqualTo(text)
            assertThat(read(text, Charset.forName(charset)).entries).isNotEmpty()
        }
    }

    @Test
    fun theDatesOfTheDeviceAreReadInEveryLanguage() {
        for (language in AppLanguage.entries) {
            val locale = Locale.forLanguageTag(language.tag)
            for (style in listOf(DateFormat.MEDIUM, DateFormat.LONG)) {
                val format = DateFormat.getDateInstance(style, locale).apply { timeZone = utc }
                for (month in 0..11) {
                    val day = GregorianCalendar(utc).apply { clear(); set(2025, month, 17) }
                    val text = format.format(day.time)
                    val moment = DateReader(DateOrder.DAY_FIRST, now, utc).read(text)
                    val found = moment?.let { GregorianCalendar(utc).apply { timeInMillis = it.millis } }
                    assertThat("${language.tag} $text ${found?.get(Calendar.MONTH)} ${found?.get(Calendar.DAY_OF_MONTH)}")
                        .isEqualTo("${language.tag} $text $month 17")
                }
            }
        }
    }

    @Test
    fun whatKnownAppsWriteIsUnderstood() {
        val monefy = read(
            "date,account,category,amount,currency,converted amount,currency,description\n" +
                "13/09/2026,Cash,To 'Card',\"-5\u00A0000.00\",USD,1,USD,\n13/09/2026,Card,From 'Cash',\"5\u00A0000.00\",USD,1,USD,\n" +
                "14/09/2026,Card,Initial balance 'Card',10,USD,10,USD,\n"
        )
        assertThat(lines(monefy)).containsExactly("TRANSFER 5000.00 Cash Card", "BALANCE_UP 10 Card").inOrder()

        val cashew = read(
            "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective\n" +
                "Cash,60.0,USD,In,\"Transferred Balance\nBank → Cash\",2026-02-01 10:15:00.000,true,null,Balance Correction,,,,,,\n" +
                "Bank,-60.0,USD,Out,\"Transferred Balance\nBank → Cash\",2026-02-01 10:14:59.000,false,null,Balance Correction,,,,,,\n"
        )
        assertThat(lines(cashew)).containsExactly("TRANSFER 60.0 Bank Cash")

        val own = read("Date,Type,Amount,Category,Description,Wallet\n2026-03-15 10:30:05,EXPENSE,-50.00,Food & Dining,\"'=1+1, two\",Cash\n")
        assertThat(lines(own)).containsExactly("EXPENSE 50.00 Cash =1+1, two")
        assertThat(own.entries.single().time).isEqualTo(GregorianCalendar(utc).apply { clear(); set(2026, Calendar.MARCH, 15, 10, 30, 5) }.timeInMillis)
    }

    @Test
    fun theNamesOfTheCategoriesAreThereInEveryLanguage() {
        val names = TranslatedCategoryNames(InstrumentationRegistry.getInstrumentation().targetContext).get()
        assertThat(names.getValue("expense_food")).containsAtLeast("Food & dining", "الطعام", "Еда", "餐饮")
        assertThat(names.getValue("income_salary").size).isAtLeast(8)
    }
}

package com.youssefsolh.personalwallet.data.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone

class CsvFormatTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private lateinit var savedLocale: Locale

    // 15 Mar 2026 10:30:05 UTC
    private val moment = 1_773_570_605_000L

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
    }

    private val food = Category(id = "cat1", name = "Food, drinks", icon = "🍔", color = "#FF0000", type = TransactionType.EXPENSE)

    private fun row(
        description: String = "Lunch",
        type: TransactionType = TransactionType.EXPENSE,
        amount: String = "50",
        from: String? = "wallet1",
        to: String? = null,
        destinationAmount: String? = null,
        category: Category? = food
    ) = TransactionWithCategory(
        transaction = Transaction(
            id = "tx1",
            amount = BigDecimal(amount),
            type = type,
            description = description,
            categoryId = category?.id ?: "none",
            fromWalletId = from,
            toWalletId = to,
            timestamp = moment,
            destinationAmount = destinationAmount?.let { BigDecimal(it) }
        ),
        category = category,
        currentWalletId = "wallet1",
        unit = MoneyUnit("$")
    )

    private fun csv(rows: List<TransactionWithCategory>, detailed: Boolean = false, walletName: String = "Everyday"): List<String> {
        val out = StringBuilder()
        CsvFormat.write(out, rows, walletName, "USD", detailed, utc)
        return out.toString().removePrefix(CsvFormat.BYTE_ORDER_MARK).trimEnd('\n').split('\n')
    }

    @Test
    fun `the file starts with a byte order mark so spreadsheets read it as UTF-8`() {
        val out = StringBuilder()
        CsvFormat.write(out, emptyList(), "Everyday", "USD", false, utc)
        assertThat(out.toString()).startsWith(CsvFormat.BYTE_ORDER_MARK + "Date,Type,Amount")
    }

    @Test
    fun `basic export has one line per transaction`() {
        val lines = csv(listOf(row()))
        assertThat(lines).containsExactly(
            "Date,Type,Amount,Category,Description,Wallet",
            "2026-03-15 10:30:05,EXPENSE,-50.00,\"Food, drinks\",Lunch,Everyday"
        ).inOrder()
    }

    @Test
    fun `detailed export adds the time, currency, colour and id`() {
        val lines = csv(listOf(row()), detailed = true)
        assertThat(lines).containsExactly(
            "Date,Time,Type,Amount,Currency,Category,Category Color,Description,Wallet,Transaction ID",
            "2026-03-15,10:30:05,EXPENSE,-50.00,USD,\"Food, drinks\",#FF0000,Lunch,Everyday,tx1"
        ).inOrder()
    }

    @Test
    fun `money coming in is positive and an incoming transfer uses the credited amount`() {
        val income = row(type = TransactionType.INCOME, from = null, to = "wallet1", amount = "1200.5")
        val transferIn = row(type = TransactionType.TRANSFER, from = "wallet2", to = "wallet1", amount = "100", destinationAmount = "92")
        val lines = csv(listOf(income, transferIn))
        assertThat(lines[1]).contains(",INCOME,1200.50,")
        assertThat(lines[2]).contains(",TRANSFER,92.00,")
    }

    @Test
    fun `the fee of a transfer is named, because it has no description`() {
        val fee = row(description = "").let { it.copy(transaction = it.transaction.copy(relatedTransactionId = "tx0")) }
        assertThat(csv(listOf(fee))[1]).endsWith(",Transfer fee,Everyday")
        assertThat(csv(listOf(fee), detailed = true)[1]).contains(",Transfer fee,Everyday,")
        assertThat(csv(listOf(row(description = "")))[1]).endsWith(",,Everyday")
    }

    @Test
    fun `a transaction without a category is exported as uncategorized`() {
        assertThat(csv(listOf(row(category = null)))[1]).contains(",Uncategorized,")
    }

    @Test
    fun `dates and numbers do not follow the device's language`() {
        // Arabic formats dates with Eastern Arabic digits by default
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        val lines = csv(listOf(row()))
        assertThat(lines[1]).startsWith("2026-03-15 10:30:05,EXPENSE,-50.00,")
    }

    @Test
    fun `quotes, commas and line breaks are escaped`() {
        assertThat(CsvFormat.text("plain")).isEqualTo("plain")
        assertThat(CsvFormat.text("a,b")).isEqualTo("\"a,b\"")
        assertThat(CsvFormat.text("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"")
        assertThat(CsvFormat.text("two\nlines")).isEqualTo("\"two\nlines\"")
        assertThat(CsvFormat.text("")).isEmpty()
    }

    @Test
    fun `text that a spreadsheet would run as a formula is made plain text`() {
        assertThat(CsvFormat.text("=HYPERLINK(\"http://example.com\")")).isEqualTo("\"'=HYPERLINK(\"\"http://example.com\"\")\"")
        assertThat(CsvFormat.text("+1 for lunch")).isEqualTo("'+1 for lunch")
        assertThat(CsvFormat.text("-5 refund")).isEqualTo("'-5 refund")
        assertThat(CsvFormat.text("@home")).isEqualTo("'@home")
        // In the middle of the text these characters are harmless
        assertThat(CsvFormat.text("a=b")).isEqualTo("a=b")
    }

    @Test
    fun `a formula after a separator is made plain text as well`() {
        // Excel in many languages ends a cell at every semicolon, others at a tab or a bar
        assertThat(CsvFormat.text("Lunch;=cmd|'/C calc'!A0;")).isEqualTo("\"Lunch;'=cmd|'/C calc'!A0;\"")
        for (separator in listOf(";", "; ", ";;", "\t", "|", "\n", "\r\n", ";\u00A0", ";\u200B")) {
            for (sign in listOf("=", "+", "-", "@")) {
                assertThat(CsvFormat.text("Lunch${separator}${sign}1").trim('"')).isEqualTo("Lunch${separator}'${sign}1")
            }
        }
        // A quotation mark in front does not hide it
        assertThat(CsvFormat.text("Lunch;\"=1+1;")).isEqualTo("\"Lunch;\"\"'=1+1;\"")
        assertThat(CsvFormat.text("Lunch,=1")).isEqualTo("\"Lunch,'=1\"")
        assertThat(CsvFormat.text("Lunch, =1")).isEqualTo("\"Lunch, '=1\"")
        assertThat(CsvFormat.text(" \t =1").trim('"')).isEqualTo(" \t '=1")
    }

    @Test
    fun `the wide signs of Chinese and Japanese keyboards count as well`() {
        assertThat(CsvFormat.text("＝1＋1")).isEqualTo("'＝1＋1")
        for (sign in listOf("＝", "＋", "－", "＠")) {
            assertThat(CsvFormat.text(sign + "SUM(A1)")).isEqualTo("'" + sign + "SUM(A1)")
            assertThat(CsvFormat.text("午餐;" + sign + "1")).isEqualTo("\"午餐;'" + sign + "1\"")
        }
    }

    @Test
    fun `ordinary texts stay as they were typed`() {
        val texts = listOf(
            "2+2 rooms @home", "a=b", "T-shirt - blue", "C++ course", "alex@example.com", "Bus | tram", "Tea; coffee", "50% off",
            "Lunch, -5 coupon", "Dinner, @Home", "Tickets, +1 guest", "He said \"-5\"", "💰=🍕", "قهوة + شاي", "½ - ¼", ""
        )
        for (text in texts) {
            val field = CsvFormat.text(text)
            val content = if (field.startsWith("\"")) field.drop(1).dropLast(1).replace("\"\"", "\"") else field
            assertThat(content).isEqualTo(text)
        }
    }

    @Test(timeout = 5_000)
    fun `a text of nothing but separators takes no longer than any other`() {
        assertThat(CsvFormat.text("\t".repeat(1_000_000))).hasLength(1_000_002)
    }

    @Test
    fun `a description that starts like a formula is guarded in the file`() {
        assertThat(csv(listOf(row(description = "=1+1")))[1]).endsWith(",'=1+1,Everyday")
    }

    @Test
    fun `the file name is safe whatever the wallet is called`() {
        assertThat(CsvFormat.fileName("Everyday account", detailed = false, now = moment, timeZone = utc))
            .isEqualTo("transactions_Everyday_account_20260315_103005.csv")
        assertThat(CsvFormat.fileName("../../etc/passwd", detailed = true, now = moment, timeZone = utc))
            .isEqualTo("transactions_detailed_etc_passwd_20260315_103005.csv")
        assertThat(CsvFormat.fileName("💰", detailed = false, now = moment, timeZone = utc))
            .isEqualTo("transactions_wallet_20260315_103005.csv")
    }

    @Test
    fun `a very long wallet name is cut short in the file name`() {
        val name = CsvFormat.fileName("a".repeat(200), detailed = false, now = moment, timeZone = utc)
        assertThat(name).isEqualTo("transactions_" + "a".repeat(40) + "_20260315_103005.csv")
    }
}

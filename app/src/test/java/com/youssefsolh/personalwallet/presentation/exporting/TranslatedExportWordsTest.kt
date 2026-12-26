package com.youssefsolh.personalwallet.presentation.exporting

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportData
import com.youssefsolh.personalwallet.domain.exporting.ExportSummary
import com.youssefsolh.personalwallet.domain.exporting.ExportColumn
import com.youssefsolh.personalwallet.domain.exporting.ExportTable
import com.youssefsolh.personalwallet.domain.exporting.ExportTables
import com.youssefsolh.personalwallet.domain.exporting.ExportWord
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.BelongingWithValues
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CircleWithDetails
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.LoanWithPayments
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale
import java.math.BigDecimal

/** The words of the tables in every language. That the import knows them again is in OwnTablesTest. */
@RunWith(RobolectricTestRunner::class)
class TranslatedExportWordsTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun inEveryLanguage(check: (name: String, words: TranslatedExportWords) -> Unit) {
        assertThat(AppLanguage.entries).hasSize(10)
        for (language in AppLanguage.entries) {
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            Locale.setDefault(language.localeIn("US"))
            check(language.name, TranslatedExportWords(context))
        }
    }

    private val period = ReportBuckets.Range(time.at("2026-01-01"), time.at("2027-01-01") - 1)
    private val choices = listOf(ExportChoice(withPhotos = true), ExportChoice(period = period))

    /** One of everything that has a table or a column only for those who use it. */
    private val used = ExportData(
        wallets = listOf(Wallet("w", "Cash", BigDecimal.ONE, checkedUntil = 1)), categories = emptyList(), currencies = emptyList(),
        recurring = listOf(
            RecurringTransaction(
                "r", BigDecimal.TEN, TransactionType.EXPENSE, "Music", "c", "w", null, RecurrenceFrequency.MONTHLY, startDate = 0,
                isSubscription = true, trialEndsOn = 1, previousAmount = BigDecimal.ONE, amountChangedOn = 1
            )
        ),
        debts = listOf(PersonDebtWithPayments(PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal.ONE, "USD", date = 0, expenseId = "t"))),
        circles = listOf(
            CircleWithDetails(
                SavingsCircle("o", "Family", "USD", BigDecimal.TEN, RecurrenceFrequency.MONTHLY, startDay = 1, rounds = 2), listOf(CircleMember("m", "o", "Kim")),
                listOf(CirclePayment("p", "o", "m", 1, CirclePaymentDirection.PAID_IN, BigDecimal.TEN, day = 1))
            )
        ),
        loans = listOf(
            LoanWithPayments(
                Loan("l", "Car", currency = "USD", owedAtStart = BigDecimal.TEN, startedOn = 1, firstDueDay = 1, kind = LoanKind.NO_INTEREST, payment = BigDecimal.ONE),
                listOf(LoanPayment("n", "l", day = 1, principal = BigDecimal.ONE))
            )
        ),
        belongings = listOf(
            BelongingWithValues(Belonging("b", "Ring", BelongingKind.GOLD, "USD"), listOf(BelongingValue("v", "b", day = 1, value = BigDecimal.TEN)))
        )
    )

    @Test
    fun `every column of a table has a name of its own`() = inEveryLanguage { language, words ->
        for (choice in choices) {
            val tables = ExportTables(used, choice, words)
            val columns = tables.others().associate { it.table to it.columns } + (ExportTable.TRANSACTIONS to tables.transactions.columns)
            assertWithMessage(language).that(columns.keys).containsExactlyElementsIn(ExportTable.entries)
            for ((table, names) in columns) {
                val headings = names.map(words::of)
                assertWithMessage("$language $table").that(headings.map { it.lowercase() }).containsNoDuplicates()
                // Whoever looks up a column by its name must not stumble over a blank or a quotation mark
                assertWithMessage("$language $table")
                    .that(headings.filter { name -> name != name.trim() || name.isEmpty() || name.any { it in ",;\"\n" } }).isEmpty()
            }
        }
    }

    @Test
    fun `every table is a file with a name that all systems can store`() = inEveryLanguage { language, words ->
        val names = ExportTable.entries.map(words::of) + words.explanationName + words.photoFolder
        assertWithMessage(language).that(names.map { it.lowercase() }).containsNoDuplicates()
        for (name in names) {
            assertWithMessage("$language $name").that(name).doesNotContainMatch("[\\\\/:*?\"<>|\\p{Cntrl}]")
            assertWithMessage("$language $name").that(name).matches("[^ .].*[^ .]")
        }
    }

    @Test
    fun `whoever has no circles, loans or belongings gets no tables for them`() {
        val tables = ExportTables(ExportData(emptyList(), emptyList(), emptyList()), ExportChoice(), TranslatedExportWords(context))
        assertThat(tables.others().map { it.table }).containsExactly(
            ExportTable.WALLETS, ExportTable.GOALS, ExportTable.BUDGETS, ExportTable.RECURRING, ExportTable.DEBTS, ExportTable.DEBT_PAYMENTS,
            ExportTable.CATEGORIES, ExportTable.CURRENCIES
        )
        assertThat(tables.transactions.columns).doesNotContain(ExportColumn.SHARED_TOTAL)
    }

    @Test
    fun `the kinds of transactions are different words`() = inEveryLanguage { language, words ->
        val kinds = listOf(ExportWord.INCOME, ExportWord.EXPENSE, ExportWord.TRANSFER, ExportWord.ADJUSTMENT, ExportWord.DEBT)
        assertWithMessage(language).that(kinds.map(words::of)).containsNoDuplicates()
        assertWithMessage(language).that(words.of(ExportWord.YES)).isNotEqualTo(words.of(ExportWord.NO))
        assertWithMessage(language).that(words.of(ExportWord.OPEN_TRANSFER_DEBT)).isNotEqualTo(words.of(ExportWord.SETTLED_TRANSFER_DEBT))
    }

    private fun summary(choice: ExportChoice, wallets: List<String> = emptyList(), photos: Int = 0, missing: Int = 0) = ExportSummary(
        time = time.at("2026-12-24T17:00"), choice = choice, style = CsvStyle(';', ','), wallets = wallets,
        rows = ExportTable.entries.withIndex().associate { (index, table) -> table to 1_200 + index }, photoCount = photos, missingPhotoCount = missing
    )

    @Test
    fun `the explanation has the dates and numbers of the tables, in digits that everybody can compare`() = inEveryLanguage { language, words ->
        val text = words.explanation(summary(ExportChoice(period = period), listOf("Cash", "Trip"), photos = 5, missing = 2))
        for (part in listOf("2026-12-24", "2026-01-01", "2026-12-31", "Cash", "Trip", "“;”".trim('“', '”'), words.photoFolder)) {
            assertWithMessage(language).that(text).contains(part)
        }
        ExportTable.entries.forEachIndexed { index, table -> assertWithMessage(language).that(text).contains("${words.of(table)}.csv: ${1_200 + index}\n") }
        assertWithMessage(language).that(text.filter { it.isDigit() && it !in '0'..'9' }).isEmpty()
        // No parameter was forgotten
        assertWithMessage(language).that(text).doesNotContainMatch("%[0-9]?\\$?[sd]")
    }

    @Test
    fun `the explanation says only what is so`() {
        val words = TranslatedExportWords(context)
        val all = words.explanation(summary(ExportChoice()))
        assertThat(all).contains("Transactions: all\n")
        assertThat(all).doesNotContain("Only about")
        assertThat(all).doesNotContain("pictures")
        assertThat(all).doesNotContain("couldn't be included")
        assertThat(all).endsWith("Keep them somewhere safe.\n")
    }
}

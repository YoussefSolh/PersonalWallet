package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.BelongingRepository
import com.youssefsolh.personalwallet.domain.repository.BudgetRepository
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ExportEverythingUseCaseTest {

    /** What happened, in its order: which transactions were read, what was written, and when the look at the database was over. */
    private val events = ArrayList<String>()

    private val cash = Wallet(id = "w", name = "Cash", balance = BigDecimal.ZERO, currency = "USD")

    private fun transaction(number: Int) = Transaction(
        id = "t%06d".format(number), amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "Entry $number", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = number.toLong()
    )

    /** Makes the transactions only when they are asked for. */
    private inner class Entries(private val count: Int, private val photos: List<Attachment> = emptyList()) : ExportRepository {
        override suspend fun getWalletsEvenIfDeleted() = listOf(cash)
        override suspend fun countTransactions(start: Long) = count - maxOf(start, 0L).toInt()
        override suspend fun getTransactions(start: Long, after: Transaction?, limit: Int): List<Transaction> {
            val first = after?.let { it.timestamp.toInt() + 1 } ?: maxOf(start, 0L).toInt()
            events += "read $first"
            return (first until minOf(count, first + limit)).map(::transaction)
        }
        override suspend fun getWalletsOf(transactionIds: List<String>) = emptyMap<String, String>()
        override suspend fun getPhotos() = photos
    }

    private val written = LinkedHashMap<String, Int>()

    private val target = object : ExportTarget {
        override suspend fun addTable(name: String, headings: List<String>, write: suspend (addRow: (List<ExportCell>) -> Unit) -> Unit) {
            written[name] = 0
            write { row ->
                check(row.size == headings.size)
                written[name] = written.getValue(name) + 1
                if (name == ExportTable.TRANSACTIONS.name) events += "row"
            }
        }
        override suspend fun addText(name: String, text: String) { written[name] = text.lines().size }
        override suspend fun addPicture(folder: String, name: String, picture: ByteArray) {
            events += "picture"
            written["$folder/$name"] = picture.size
        }
    }

    private val runner = object : TransactionRunner {
        override suspend fun <R> runInTransaction(block: suspend () -> R): R = block().also { events += "database done" }
    }

    private val attachments: AttachmentRepository = mockk()

    private fun useCase(entries: ExportRepository): ExportEverythingUseCase {
        val categories: CategoryRepository = mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) }
        val currencies: CurrencyRepository = mockk {
            every { getAllCurrencies() } returns flowOf(listOf(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)))
        }
        val budgets: BudgetRepository = mockk { coEvery { getBudgets() } returns flowOf(emptyList()) }
        val recurring: RecurringTransactionRepository = mockk { coEvery { getAll() } returns flowOf(emptyList()) }
        val debts: PersonDebtRepository = mockk { coEvery { getAll() } returns flowOf(emptyList()) }
        val circles: CircleRepository = mockk { every { observeAll() } returns flowOf(emptyList()) }
        val loans: LoanRepository = mockk { every { observeAll() } returns flowOf(emptyList()) }
        val belongings: BelongingRepository = mockk { every { observeAll() } returns flowOf(emptyList()) }
        return ExportEverythingUseCase(
            entries, categories, currencies, budgets, recurring, debts, attachments, FakeDebitCards(), circles, loans, belongings, runner
        )
    }

    private suspend fun ExportEverythingUseCase.run(choice: ExportChoice = ExportChoice(), onStep: (Float) -> Unit = {}) =
        this(choice, PlainWords, CsvStyle.WITH_POINT, target, now = 7L, onStep)

    @Test
    fun `a hundred thousand transactions are never in memory together`() = runTest {
        val steps = ArrayList<Float>()
        val summary = useCase(Entries(100_000)).run(onStep = steps::add)

        assertThat(written[ExportTable.TRANSACTIONS.name]).isEqualTo(100_000)
        assertThat(summary.rows[ExportTable.TRANSACTIONS]).isEqualTo(100_000)
        // The rows of a page are written before the next page is read, so no more than one page has to be kept
        var unwritten = 0
        for (event in events) {
            if (event.startsWith("read")) {
                assertThat(unwritten).isEqualTo(0)
                unwritten = minOf(ExportEverythingUseCase.PAGE, 100_000 - event.removePrefix("read ").toInt())
            } else if (event == "row") {
                unwritten--
            }
        }
        assertThat(unwritten).isEqualTo(0)
        assertThat(steps).isInOrder()
        assertThat(steps.size).isAtLeast(100)
        assertThat(steps.last()).isEqualTo(1f)
    }

    @Test
    fun `every table is there, also an empty one, and the explanation comes last`() = runTest {
        val summary = useCase(Entries(3)).run()
        assertThat(written.keys).containsExactlyElementsIn(ExportTable.entries.filterNot { it.isOnlyForUsers }.map { it.name } + "EXPLANATION").inOrder()
        assertThat(summary.rows.keys).containsExactlyElementsIn(ExportTable.entries.filterNot { it.isOnlyForUsers }).inOrder()
        assertThat(summary.rows[ExportTable.WALLETS] to summary.rows[ExportTable.DEBTS]).isEqualTo(1 to 0)
        assertThat(summary.time).isEqualTo(7L)
    }

    @Test
    fun `an empty app and a page that is just full come to an end`() = runTest {
        assertThat(useCase(Entries(0)).run().rows[ExportTable.TRANSACTIONS]).isEqualTo(0)
        assertThat(useCase(Entries(ExportEverythingUseCase.PAGE)).run().rows[ExportTable.TRANSACTIONS]).isEqualTo(ExportEverythingUseCase.PAGE)
    }

    @Test
    fun `what is before the period is not even read`() = runTest {
        val summary = useCase(Entries(2_000)).run(ExportChoice(period = ReportBuckets.Range(1_000, 1_009)))
        assertThat(events.first { it.startsWith("read") }).isEqualTo("read 1000")
        assertThat(summary.rows[ExportTable.TRANSACTIONS]).isEqualTo(10)
    }

    private fun photo(id: String, recordId: String) = Attachment(id, recordId, "$id.photo", "key", "sum", 1L, createdAt = 1L)

    @Test
    fun `pictures are only opened when the database is free again, and one that is damaged is counted`() = runTest {
        val photos = listOf(photo("a", "t000001"), photo("b", "t000002"))
        coEvery { attachments.read(match { it.id == "a" }) } returns Result.success(ByteArray(12))
        coEvery { attachments.read(match { it.id == "b" }) } returns Result.failure(IllegalStateException())
        val steps = ArrayList<Float>()

        val summary = useCase(Entries(5, photos)).run(ExportChoice(withPhotos = true), steps::add)

        assertThat(events.indexOf("picture")).isGreaterThan(events.indexOf("database done"))
        assertThat(written.filterKeys { it.startsWith("PHOTOS/") }).containsExactly("PHOTOS/1970-01-01 Entry 1.jpg", 12)
        assertThat(summary.photoCount to summary.missingPhotoCount).isEqualTo(1 to 1)
        assertThat(steps).isInOrder()
        // The pictures take longer than five transactions
        assertThat(steps.first()).isLessThan(0.1f)
    }

    @Test
    fun `no photo is looked for unless the user wants them`() = runTest {
        val summary = useCase(Entries(5, listOf(photo("a", "t000001")))).run()
        assertThat(summary.photoCount).isEqualTo(0)
        assertThat(events).doesNotContain("picture")
    }

    @Test
    fun `it stops between two pages when it is cancelled`() = runTest {
        var isCancelled = false
        val job = launch {
            try {
                useCase(Entries(5_000)).run(onStep = { step -> if (step > 0.3f) coroutineContext.job.cancel() })
            } catch (e: CancellationException) {
                isCancelled = true
                throw e
            }
        }
        job.join()
        assertThat(isCancelled).isTrue()
        assertThat(events.count { it.startsWith("read") }).isEqualTo(4)
        assertThat(written.keys).containsExactly(ExportTable.TRANSACTIONS.name)
    }
}

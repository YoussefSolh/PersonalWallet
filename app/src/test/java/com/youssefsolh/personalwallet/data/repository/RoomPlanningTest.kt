package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.util.concurrent.CyclicBarrier

/** Bills and recurring transactions on a real database, where two runs really happen at the same time. */
@RunWith(RobolectricTestRunner::class)
class RoomPlanningTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val session = MutableStateFlow<User?>(User(id = "alex", email = "", displayName = null, photoUrl = null))
    private val auth: AuthRepository = mockk {
        every { getCurrentUser() } returns session
        coEvery { getDeviceGuestId() } returns "guest_1"
    }
    private val users = CurrentUserProvider(auth)
    private val runner = RoomTransactionRunner(database, users)
    private val wallets = WalletRepositoryImpl(database.walletDao(), users)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), users)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), users)

    private fun addTransaction() = AddTransactionUseCase(transactions, WalletBalanceUpdater(wallets, currencies), runner)

    /** The worker and the open app each have their own. */
    private fun addDue() = AddDueTransactionsUseCase(recurring, wallets, addTransaction(), runner)
    private fun answerBill() = AnswerBillUseCase(recurring, wallets, addTransaction(), runner)

    @Before
    fun setup() = runBlocking {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        wallets.insertWallet(Wallet(id = "w", name = "Pocket", balance = BigDecimal("100.00"), currency = "USD"))
        Unit
    }

    @After
    fun close() = database.close()

    private fun rule(asksFirst: Boolean, start: Long) = RecurringTransaction(
        id = "r", amount = BigDecimal("2.50"), type = TransactionType.EXPENSE, description = "Bus", categoryId = "food",
        fromWalletId = "w", toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = start, asksFirst = asksFirst
    )

    private suspend fun balance(): BigDecimal = wallets.getWalletById("w")!!.balance

    /** Does [work] four times at once, with threads that wait for each other. */
    private suspend fun <T> atTheSameTime(work: suspend () -> T): List<T> = coroutineScope {
        val everybodyIsThere = CyclicBarrier(4)
        List(4) {
            async(Dispatchers.IO) {
                everybodyIsThere.await()
                work()
            }
        }.awaitAll()
    }

    @Test
    fun `the daily run and the app opened at the same moment add each date once`() = runBlocking {
        val dates = (4L downTo 0L).map { NOW - it * DAY }
        recurring.insert(rule(asksFirst = false, start = dates.first()))

        val added = atTheSameTime { addDue()(NOW).getOrThrow() }

        assertThat(added.sum()).isEqualTo(5)
        assertThat(transactions.getAllTransactions().first().map { it.timestamp }).containsExactlyElementsIn(dates)
        assertThat(balance().compareTo(BigDecimal("87.50"))).isEqualTo(0)
        assertThat(recurring.getById("r")!!.nextIndex).isEqualTo(5)
        // And again a little later
        assertThat(addDue()(NOW + 1).getOrThrow()).isEqualTo(0)
    }

    @Test
    fun `a bill answered in its notification and in the app at the same moment is added once`() = runBlocking {
        recurring.insert(rule(asksFirst = true, start = NOW))
        // Nobody adds it without an answer
        assertThat(addDue()(NOW).getOrThrow()).isEqualTo(0)

        val answers = atTheSameTime { answerBill().add("r", 0, NOW).getOrThrow() }

        assertThat(answers.count { it }).isEqualTo(1)
        assertThat(transactions.getAllTransactions().first()).hasSize(1)
        assertThat(balance().compareTo(BigDecimal("97.50"))).isEqualTo(0)
    }

    @Test
    fun `what was entered on a day is found by its date and by when it was typed in`() = runBlocking {
        suspend fun entry(id: String, dated: Long, typedIn: Long) = transactions.insertTransaction(
            Transaction(
                id = id, amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "food",
                fromWalletId = "w", toWalletId = null, timestamp = dated, createdAt = typedIn
            )
        )
        entry("dated", dated = 1_000, typedIn = 5_000)
        entry("typed in", dated = 10, typedIn = 1_999)
        entry("before", dated = 999, typedIn = 999)
        entry("after", dated = 2_000, typedIn = 2_000)
        entry("deleted", dated = 1_500, typedIn = 1_500)
        transactions.deleteTransaction("deleted")
        suspend fun found() = transactions.getEnteredBetween(1_000, 1_999).map { it.id }
        assertThat(found()).containsExactly("dated", "typed in")

        session.value = User(id = "somebody else", email = "", displayName = null, photoUrl = null)
        assertThat(found()).isEmpty()
    }

    private companion object {
        const val NOW = 1_773_576_000_000L
        const val DAY = 24L * 60 * 60 * 1000
    }
}

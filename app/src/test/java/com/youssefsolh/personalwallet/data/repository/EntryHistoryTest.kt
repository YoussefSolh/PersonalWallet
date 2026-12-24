package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import com.youssefsolh.personalwallet.domain.model.TransactionType.TRANSFER
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.usecase.FindDescriptionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetEntryHabitsUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import kotlin.system.measureTimeMillis

/** What the form of a transaction learns from earlier ones, read from a real database in memory. */
@RunWith(RobolectricTestRunner::class)
class EntryHistoryTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val auth: AuthRepository = mockk()
    private val users = CurrentUserProvider(auth)
    private val runner = RoomTransactionRunner(database, users)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), users)
    private val recurring = RecurringTransactionRepositoryImpl(database.recurringTransactionDao(), users)
    private val history = EntryHistoryImpl(database.entryHistoryDao(), users)

    private val day = 24L * 60 * 60 * 1000
    private val now = 2_000 * day

    @Before
    fun setup() {
        every { auth.getCurrentUser() } returns flowOf(User(id = "alex", email = "", displayName = null))
        coEvery { auth.getDeviceGuestId() } returns "guest_1"
    }

    @After
    fun close() = database.close()

    private fun transaction(
        id: String,
        description: String,
        daysAgo: Int,
        type: TransactionType = EXPENSE,
        category: String = "food",
        amount: String = "5.00",
        wallet: String = "cash"
    ) = Transaction(
        id = id, amount = BigDecimal(amount), type = type, description = description, categoryId = category,
        fromWalletId = wallet.takeIf { type != INCOME }, toWalletId = wallet.takeIf { type != EXPENSE },
        timestamp = now - daysAgo * day, createdAt = now - daysAgo * day
    )

    @Test
    fun `transfers, debts, corrections and deleted entries are no habits`() = runBlocking {
        listOf(
            transaction("1", "Coffee", 3, amount = "3.50"),
            transaction("2", "Salary", 2, type = INCOME, category = "pay", wallet = "bank"),
            transaction("3", "To savings", 1, type = TRANSFER, category = SystemCategories.TRANSFER),
            transaction("4", "Sam", 1, category = SystemCategories.DEBT_LENT),
            transaction("5", "", 1, category = SystemCategories.ADJUSTMENT_EXPENSE),
            transaction("6", "Mistake", 1).copy(isDeleted = true)
        ).forEach { transactions.insertTransaction(it) }
        database.transactionDao().insertTransaction(transaction("7", "Someone else's", 0).toEntity("sam"))

        val latest = history.latest(limit = 10)
        assertThat(latest.map { it.description }).containsExactly("Salary", "Coffee").inOrder()
        assertThat(latest.first().walletId).isEqualTo("bank")
        assertThat(latest.last().amount).isEqualTo(BigDecimal("3.50"))
        assertThat(history.latest(limit = 1)).hasSize(1)
        assertThat(history.descriptions(EXPENSE).map { it.description }).containsExactly("Coffee")
        assertThat(history.descriptions(TRANSFER)).isEmpty()
        Unit
    }

    @Test
    fun `a description comes with what it was used with last`() = runBlocking {
        listOf(
            transaction("1", "Lunch", 9, amount = "8.00", wallet = "card"),
            transaction("2", "Lunch", 2, amount = "11.00", wallet = "cash", category = "work"),
            transaction("3", "Lunch", 5, amount = "9.00", wallet = "card"),
            transaction("4", "", 1)
        ).forEach { transactions.insertTransaction(it) }

        val lunch = history.descriptions(EXPENSE).single()
        assertThat(lunch.amount).isEqualTo(BigDecimal("11.00"))
        assertThat(lunch.walletId).isEqualTo("cash")
        assertThat(lunch.categoryId).isEqualTo("work")
        assertThat(lunch.timestamp).isEqualTo(now - 2 * day)
        assertThat(lunch.uses).isEqualTo(3)
    }

    @Test
    fun `entries of a recurring transaction are neither suggested nor found`() = runBlocking {
        recurring.insert(
            RecurringTransaction(
                id = "r", amount = BigDecimal("950.00"), type = EXPENSE, description = "Rent", categoryId = "home",
                fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = now
            )
        )
        transactions.insertTransaction(transaction("1", "Rent", 1, category = "home", amount = "950.00", wallet = "bank"))
        transactions.insertTransaction(transaction("2", "Repair", 2, wallet = "cash"))

        val habits = GetEntryHabitsUseCase(history, recurring)(now)
        assertThat(habits.suggestions(EXPENSE).map { it.description }).containsExactly("Repair")
        assertThat(habits.lastWalletId).isEqualTo("cash")
        assertThat(habits.categoryUse.keys).containsExactly("food")

        val find = FindDescriptionsUseCase(history, recurring)
        assertThat(find(EXPENSE, "re", now).map { it.description }).containsExactly("Repair")
        assertThat(find(TRANSFER, "re", now)).isEmpty()
        Unit
    }

    @Test
    fun `it stays quick with twenty thousand entries`() = runBlocking {
        val dao = database.transactionDao()
        runner.runInTransaction {
            repeat(20_000) { n ->
                val type = if (n % 60 == 0) INCOME else EXPENSE
                dao.insertTransaction(
                    transaction("t$n", "Покупка ${n % 5_000}", n / 11, type, category = "c${n % 30}", amount = "${n % 90}.50").toEntity("alex")
                )
            }
        }
        val getHabits = GetEntryHabitsUseCase(history, recurring)
        val find = FindDescriptionsUseCase(history, recurring)
        getHabits(now)

        val openingTheForm = measureTimeMillis { assertThat(getHabits(now).suggestions(EXPENSE)).hasSize(4) }
        val firstLetter = measureTimeMillis { assertThat(find(EXPENSE, "п", now)).hasSize(4) }
        val nextLetters = measureTimeMillis { "покупка 12".indices.forEach { find(EXPENSE, "покупка 12".take(it + 1), now) } }

        // They take 10, 150 and 20 milliseconds on their own; the limits leave room for a busy machine
        println("Opening the form: $openingTheForm ms, first letter: $firstLetter ms, ten letters: $nextLetters ms")
        assertThat("form $openingTheForm, first $firstLetter, next $nextLetters").isEmpty()
        assertThat(openingTheForm).isLessThan(1_000)
        assertThat(firstLetter).isLessThan(4_000)
        assertThat(nextLetters).isLessThan(2_000)
    }
}

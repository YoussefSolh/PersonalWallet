package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** How much there is to lose, and whether it has changed since a backup. */
@RunWith(RobolectricTestRunner::class)
class DataUseTest {

    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WalletDatabase::class.java)
        .allowMainThreadQueries().build()
    private val userData = UserDataRepositoryImpl(
        database.walletDao(), database.transactionDao(), database.categoryDao(), database.currencyDao(),
        database.budgetDao(), database.recurringTransactionDao(), database.personDebtDao(), database.attachmentDao(), database.debitCardDao(), database.savingsCircleDao(), database.loanDao(), database.belongingDao(), database.ownerDao()
    )

    @After
    fun close() = database.close()

    private suspend fun use() = userData.observeUse(ALEX).first()

    private suspend fun add(wallet: Wallet, owner: String = ALEX) = database.walletDao().insertWallet(wallet.toEntity(owner))
    private suspend fun add(transaction: Transaction, owner: String = ALEX) =
        database.transactionDao().insertTransaction(transaction.toEntity(owner))

    private fun wallet(id: String = "w", balance: String = "0", at: Long = 5) =
        Wallet(id = id, name = id, balance = BigDecimal(balance), createdAt = at, updatedAt = at)

    private fun expense(id: String, at: Long = 5) = Transaction(
        id = id, amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = at, updatedAt = at
    )

    private fun debt(at: Long = 5) = PersonDebt("d", "Sam", DebtDirection.LENT, BigDecimal.TEN, "USD", date = 1, createdAt = at, updatedAt = at)

    @Test
    fun `the empty wallet that every new app begins with is no data`() = runBlocking {
        assertThat(use()).isEqualTo(DataUse(entries = 0, since = null, isEmpty = true))
        add(wallet(at = 5))
        assertThat(use()).isEqualTo(DataUse(entries = 0, since = 5, isEmpty = true))
    }

    @Test
    fun `money in it, a second one, a transaction or a debt is`() = runBlocking {
        add(wallet(balance = "0.50"))
        assertThat(use().isEmpty).isFalse()
        database.walletDao().updateWallet(wallet(balance = "0.00").toEntity(ALEX))
        assertThat(use().isEmpty).isTrue()
        add(wallet("second", at = 9))
        assertThat(use()).isEqualTo(DataUse(entries = 0, since = 5, isEmpty = false))
        add(expense("t"))
        database.personDebtDao().insertDebt(debt().toEntity(ALEX))
        assertThat(use().entries).isEqualTo(2)
    }

    @Test
    fun `it is not counted any further than is needed, and nobody else's data is`() = runBlocking {
        add(wallet())
        repeat(120) { add(expense("t$it")) }
        add(expense("theirs"), owner = "somebody else")
        assertThat(use().entries).isEqualTo(100)
        assertThat(userData.observeUse("somebody else").first().entries).isEqualTo(1)
    }

    @Test
    fun `a change of any kind is noticed, and only what came after`() = runBlocking {
        val changes: Map<String, suspend (Long) -> Unit> = mapOf(
            "wallet" to { add(wallet(at = it)) },
            "transaction" to { add(expense("t", at = it)) },
            "category" to { at ->
                database.categoryDao().insertCategory(
                    Category(id = "c", name = "Own", type = TransactionType.EXPENSE, icon = "", color = "#000000", createdAt = at, updatedAt = at)
                        .toEntity(ALEX)
                )
            },
            "budget" to { at ->
                database.budgetDao().insertBudget(
                    Budget(id = "b", categoryId = "food", amount = BigDecimal.ONE, currency = "USD", createdAt = at, updatedAt = at).toEntity(ALEX)
                )
            },
            "recurring" to { at ->
                database.recurringTransactionDao().insert(
                    RecurringTransaction(
                        id = "r", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "Rent", categoryId = "home",
                        fromWalletId = "w", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 1,
                        createdAt = at, updatedAt = at
                    ).toEntity(ALEX)
                )
            },
            "debt" to { database.personDebtDao().insertDebt(debt(at = it).toEntity(ALEX)) },
            "payment" to { at ->
                database.personDebtDao().insertPayment(DebtPayment("p", "d", BigDecimal.ONE, date = 1, transactionId = null, createdAt = at).toEntity(ALEX))
            },
            "photo" to { database.attachmentDao().insert(Attachment("a", "t", "file", "key", "sum", size = 1, createdAt = it).toEntity(ALEX)) },
            "debit card" to { database.debitCardDao().insert(DebitCard("dc", "w", "Visa", createdAt = it, updatedAt = it).toEntity(ALEX)) }
        )
        var time = 1_000L
        for ((kind, change) in changes) {
            time += 100
            assertWithMessage(kind).that(userData.wasChangedAfter(ALEX, time - 1)).isFalse()
            change(time)
            assertWithMessage(kind).that(userData.wasChangedAfter(ALEX, time - 1)).isTrue()
            assertWithMessage(kind).that(userData.wasChangedAfter(ALEX, time)).isFalse()
            assertWithMessage(kind).that(userData.wasChangedAfter("somebody else", 0)).isFalse()
        }
    }

    private companion object {
        const val ALEX = "alex"
    }
}

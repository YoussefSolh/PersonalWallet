package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.withPerson
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.PersonDebtUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.PaymentPart
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What concerns all debts of a person at once, on a real database: only there a transaction can fail half way. */
@RunWith(RobolectricTestRunner::class)
class RoomPeopleTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val runner = RoomTransactionRunner(database, owner)
    private val wallets = WalletRepositoryImpl(database.walletDao(), database.currencyDao(), owner)
    private val transactions = TransactionRepositoryImpl(database.transactionDao(), owner)
    private val currencies = CurrencyRepositoryImpl(database.currencyDao(), runner)
    private val debts = PersonDebtRepositoryImpl(database.personDebtDao(), owner, runner)
    private val updater = WalletBalanceUpdater(wallets, currencies)
    private val useCase = PersonDebtUseCase(
        debts, transactions, wallets,
        AddTransactionUseCase(transactions, updater, runner, FakeDebitCards()),
        DeleteTransactionUseCase(transactions, updater, runner),
        UndoDeleteTransactionUseCase(transactions, updater, runner),
        runner
    )

    @Before
    fun setUp() = runBlocking<Unit> {
        currencies.insertCurrency(Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true))
        wallets.insertWallet(
            Wallet(id = "w", name = "Pocket", balance = BigDecimal("100.00"), currency = "USD", openingBalance = BigDecimal("100.00"))
        )
        useCase.add(debt("tickets", "60.00", "Sam", dueDate = 9), "w").getOrThrow()
        useCase.add(debt("lunch", "20.00", "sam "), "w").getOrThrow()
        useCase.add(debt("taxi", "30.00", "Sam", DebtDirection.BORROWED), "w").getOrThrow()
        useCase.add(debt("rent", "10.00", "Samira"), null).getOrThrow()
    }

    @After
    fun close() = database.close()

    private fun debt(
        id: String,
        amount: String,
        person: String,
        direction: DebtDirection = DebtDirection.LENT,
        dueDate: Long? = null
    ) = PersonDebt(id, person, direction, BigDecimal(amount), "USD", date = 1, dueDate = dueDate)

    private suspend fun withSam() = debts.getAll().first().withPerson("Sam")!!

    private suspend fun balance() = wallets.getWalletById("w")!!.balance

    private suspend fun assertBalancesAddUp() =
        assertThat(CheckBalancesUseCase(wallets, transactions, runner)().getOrThrow()).isEmpty()

    @Test
    fun `settling up is recorded and taken back as a whole`() = runBlocking<Unit> {
        assertThat(balance()).isEqualTo(BigDecimal("50.00"))
        val plan = PaymentPlanner.settlement(withSam().debts, "USD")

        val recorded = useCase.addPayments(plan.parts, 5, "w").getOrThrow()
        assertThat(withSam().open).isEmpty()
        assertThat(balance()).isEqualTo(BigDecimal("100.00"))
        assertBalancesAddUp()

        useCase.undoPayments(recorded).getOrThrow()
        assertThat(withSam().open).hasSize(3)
        assertThat(balance()).isEqualTo(BigDecimal("50.00"))
        assertBalancesAddUp()
    }

    @Test
    fun `when one part fails nothing is recorded`() = runBlocking<Unit> {
        val parts = listOf(PaymentPart("tickets", BigDecimal("60.00")), PaymentPart("lunch", BigDecimal("20.01")))
        assertThat(useCase.addPayments(parts, 5, "w").isFailure).isTrue()
        assertThat(withSam().debts.all { it.payments.isEmpty() }).isTrue()
        assertThat(balance()).isEqualTo(BigDecimal("50.00"))
        assertThat(transactions.getAllTransactions().first()).hasSize(3)
    }

    @Test
    fun `a name is corrected in every debt and every transaction of the person`() = runBlocking<Unit> {
        useCase.rename("Sam", "Samuel").getOrThrow()
        val all = debts.getAll().first()
        assertThat(all.associate { it.debt.id to it.debt.person })
            .containsExactly("tickets", "Samuel", "lunch", "Samuel", "taxi", "Samuel", "rent", "Samira")
        assertThat(transactions.getAllTransactions().first().map { it.description }.toSet()).containsExactly("Samuel")
    }

    @Test
    fun `a deleted payment comes back with the same transaction`() = runBlocking<Unit> {
        val recorded = useCase.addPayments(listOf(PaymentPart("lunch", BigDecimal("5.00"))), 5, "w").getOrThrow().single()
        val deleted = useCase.deletePayment("lunch", recorded.id).getOrThrow()!!
        assertThat(balance()).isEqualTo(BigDecimal("50.00"))

        useCase.restorePayment(deleted).getOrThrow()
        assertThat(debts.getById("lunch")!!.payments.map { it.id to it.transactionId })
            .containsExactly(recorded.id to recorded.transactionId)
        assertThat(transactions.getTransactionById(recorded.transactionId!!)).isNotNull()
        assertThat(balance()).isEqualTo(BigDecimal("55.00"))
        assertBalancesAddUp()
    }
}

package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class PersonDebtUseCaseTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val deleteTransaction = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val debts = PersonDebtUseCase(
        store.personDebtRepository,
        store.transactionRepository,
        store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner),
        deleteTransaction,
        store.runner
    )

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("cash", "100.00")
        store.addWallet("trip", "100.00", "EUR")
    }

    private fun debt(direction: DebtDirection = DebtDirection.LENT, amount: String = "60.00") = PersonDebt(
        id = "d", person = "Sam", direction = direction, amount = BigDecimal(amount), currency = "USD", date = 1_000L
    )

    private fun assertCash(expected: String) =
        assertThat(store.balanceOf("cash")).isEquivalentAccordingToCompareTo(BigDecimal(expected))

    private suspend fun stored() = store.personDebtRepository.getById("d")!!

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

    @Test
    fun `lending takes the money out of the wallet, and repayments bring it back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        assertCash("40")

        debts.addPayment("d", BigDecimal("25"), 2_000L, "cash").getOrThrow()
        assertCash("65")
        assertThat(stored().remaining).isEquivalentAccordingToCompareTo(BigDecimal("35"))
        assertThat(stored().isSettled).isFalse()

        debts.addPayment("d", BigDecimal("35"), 3_000L, "cash").getOrThrow()
        assertCash("100")
        assertThat(stored().isSettled).isTrue()
    }

    @Test
    fun `borrowing brings money in, and paying back takes it out`() = runTest {
        debts.add(debt(DebtDirection.BORROWED), "cash").getOrThrow()
        assertCash("160")
        debts.addPayment("d", BigDecimal("60"), 2_000L, "cash").getOrThrow()
        assertCash("100")
    }

    @Test
    fun `a debt without a wallet changes no balance`() = runTest {
        debts.add(debt(), null).getOrThrow()
        debts.addPayment("d", BigDecimal("10"), 2_000L, null).getOrThrow()
        assertCash("100")
        assertThat(store.transactions).isEmpty()
        assertThat(stored().paid).isEquivalentAccordingToCompareTo(BigDecimal("10"))
    }

    @Test
    fun `more than what is left is refused`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        assertThat(errorOf(debts.addPayment("d", BigDecimal("60.01"), 2_000L, "cash"))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        assertCash("40")
    }

    @Test
    fun `a wallet in another currency is refused`() = runTest {
        assertThat(errorOf(debts.add(debt(), "trip"))).isEqualTo(DomainError.WALLET_CURRENCY_DIFFERS)
        assertThat(store.personDebts).isEmpty()
    }

    @Test
    fun `deleting a payment opens the debt again and corrects the wallet`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("60"), 2_000L, "cash").getOrThrow()
        val payment = store.debtPayments.keys.single()

        debts.deletePayment("d", payment).getOrThrow()
        debts.deletePayment("d", payment).getOrThrow()

        assertCash("40")
        assertThat(stored().isSettled).isFalse()
    }

    @Test
    fun `deleting a debt puts every wallet back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("20"), 2_000L, "cash").getOrThrow()

        debts.delete("d").getOrThrow()

        assertCash("100")
        assertThat(store.personDebts).isEmpty()
        assertThat(store.debtPayments).isEmpty()
    }

    @Test
    fun `a debt outlives the wallet it came from`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        store.transactionRepository.deleteIncomeAndExpensesForWallet("cash")
        store.walletRepository.deleteWallet("cash")

        assertThat(stored().remaining).isEquivalentAccordingToCompareTo(BigDecimal("60"))
        assertThat(debts.delete("d").isSuccess).isTrue()
    }

    @Test
    fun `its transactions can not be changed behind its back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        val transaction = store.transactions.values.single()
        val update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)

        assertThat(errorOf(deleteTransaction(transaction))).isEqualTo(DomainError.TRANSACTION_BELONGS_TO_DEBT)
        assertThat(errorOf(update(transaction, transaction.copy(amount = BigDecimal("1")))))
            .isEqualTo(DomainError.TRANSACTION_BELONGS_TO_DEBT)
        assertCash("40")
    }

    @Test
    fun `lending and borrowing are not spending or income in reports`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("20"), 2_000L, "cash").getOrThrow()
        val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
        assertThat(amounts.load(0, Long.MAX_VALUE).rows).isEmpty()
    }

    @Test
    fun `renaming reaches the wallet's transactions`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.edit("d", "Samira", "Concert tickets", dueDate = 9_000L).getOrThrow()

        assertThat(store.transactions.values.single().description).isEqualTo("Samira: Concert tickets")
        assertThat(stored().isOverdue(now = 9_001L)).isTrue()
        assertThat(stored().isOverdue(now = 8_999L)).isFalse()
    }
}

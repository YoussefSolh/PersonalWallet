package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** Saving something and undoing it leaves every balance as it was, to the last digit. */
class UndoSavedEntryUseCaseTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val undo = UndoSavedEntryUseCase(store.transactionRepository, delete, updater, store.runner)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.9333")
        store.addWallet("cash", "100.00")
        store.addWallet("trip", "50.00", currency = "EUR")
    }

    private fun transaction(
        amount: String,
        type: TransactionType = TransactionType.EXPENSE,
        from: String? = "cash",
        to: String? = null,
        id: String = "t"
    ) = Transaction(
        id = id, amount = BigDecimal(amount), type = type, description = "Coffee", categoryId = "food",
        fromWalletId = from, toWalletId = to, timestamp = 1L
    )

    private fun stored(id: String = "t") = store.transactions.getValue(id)

    private fun assertBalances(cash: String, trip: String) {
        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal(cash))
        assertThat(store.balanceOf("trip")).isEqualTo(BigDecimal(trip))
    }

    @Test
    fun `a new entry goes away again`() = runTest {
        for (new in listOf(
            transaction("3.50"),
            transaction("20.00", TransactionType.INCOME, from = null, to = "trip"),
            transaction("10.01", TransactionType.TRANSFER, to = "trip")
        )) {
            store.transactions.clear()
            add(new).getOrThrow()

            undo(SavedEntry(stored())).getOrThrow()

            assertBalances("100.00", "50.00")
            assertThat(stored().isDeleted).isTrue()

            // A second tap does nothing more
            undo(SavedEntry(stored())).getOrThrow()
            assertBalances("100.00", "50.00")
        }
    }

    @Test
    fun `a changed entry is put back the way it was stored`() = runTest {
        add(transaction("10.00", TransactionType.TRANSFER, to = "trip")).getOrThrow()
        val before = stored()
        assertBalances("90.00", "59.33")

        // So small that what arrives has lost its digits: changing it back would arrive somewhere else
        update(before, before.copy(amount = BigDecimal("0.01"), description = "Typo")).getOrThrow()
        assertBalances("99.99", "50.01")

        undo(SavedEntry(stored(), previous = before)).getOrThrow()

        assertBalances("90.00", "59.33")
        assertThat(stored()).isEqualTo(before)
    }

    @Test
    fun `an entry that was moved to another wallet and type moves back`() = runTest {
        add(transaction("12.00")).getOrThrow()
        val before = stored()
        update(before, before.copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "trip")).getOrThrow()
        assertBalances("100.00", "62.00")

        undo(SavedEntry(stored(), previous = before)).getOrThrow()

        assertBalances("88.00", "50.00")
        assertThat(stored()).isEqualTo(before)
    }

    @Test
    fun `what has been changed again or deleted in the meantime is left alone`() = runTest {
        add(transaction("12.00")).getOrThrow()
        val before = stored()
        update(before, before.copy(amount = BigDecimal("13.00"))).getOrThrow()
        val saved = SavedEntry(stored(), previous = before)
        store.transactions["t"] = stored().copy(description = "Later", updatedAt = stored().updatedAt + 1)

        val changed = undo(saved).exceptionOrNull() as DomainException
        assertThat(changed.error).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertBalances("87.00", "50.00")

        delete(stored()).getOrThrow()
        assertThat(undo(saved).isFailure).isTrue()
        assertBalances("100.00", "50.00")
    }

    @Test
    fun `nothing goes back into a wallet that was deleted in the meantime`() = runTest {
        add(transaction("12.00")).getOrThrow()
        val before = stored()
        update(before, before.copy(fromWalletId = "trip")).getOrThrow()
        val saved = SavedEntry(stored(), previous = before)
        store.walletRepository.deleteWallet("cash")

        val refused = undo(saved).exceptionOrNull() as DomainException

        assertThat(refused.error).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(store.balanceOf("trip")).isEqualTo(BigDecimal("38.00"))
        assertThat(stored().fromWalletId).isEqualTo("trip")
    }

    @Test
    fun `nothing goes back into a wallet that has another currency by now`() = runTest {
        add(transaction("12.00")).getOrThrow()
        val before = stored()
        update(before, before.copy(fromWalletId = "trip")).getOrThrow()
        val saved = SavedEntry(stored(), previous = before)
        store.wallets["cash"] = store.wallets.getValue("cash").copy(currency = "EUR")

        val refused = undo(saved).exceptionOrNull() as DomainException

        assertThat(refused.error).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertBalances("100.00", "38.00")
    }

    @Test
    fun `a failure half way changes nothing`() = runTest {
        add(transaction("12.00", TransactionType.TRANSFER, to = "trip")).getOrThrow()
        val saved = SavedEntry(stored())
        val cash = store.balanceOf("cash")
        val trip = store.balanceOf("trip")

        store.failWalletUpdateAfter = 2
        assertThat(undo(saved).isFailure).isTrue()

        assertBalances(cash.toPlainString(), trip.toPlainString())
        assertThat(stored().isDeleted).isFalse()
    }
}

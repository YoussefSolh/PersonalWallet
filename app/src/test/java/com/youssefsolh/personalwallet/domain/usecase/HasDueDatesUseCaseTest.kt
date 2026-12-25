package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal

class HasDueDatesUseCaseTest {

    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal.ZERO)
    private val rent = RecurringTransaction(
        id = "rent", amount = BigDecimal.TEN, type = TransactionType.EXPENSE, description = "Rent", categoryId = "expense_rent",
        fromWalletId = "cash", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 0
    )

    private suspend fun hasDueDates(wallet: Wallet = cash, vararg rules: RecurringTransaction): Boolean = HasDueDatesUseCase(
        mockk { coEvery { getAllWallets() } returns flowOf(listOf(wallet)) },
        mockk { coEvery { getAll() } returns flowOf(rules.toList()) }
    )().first()

    @Test
    fun `a credit card and what has to be paid again and again are due on a day`() = runTest {
        assertThat(hasDueDates()).isFalse()
        assertThat(hasDueDates(cash.copy(kind = WalletKind.CARD))).isTrue()
        assertThat(hasDueDates(cash, rent)).isTrue()
    }

    @Test
    fun `nobody has to be told of a salary, a pause or what has ended`() = runTest {
        assertThat(hasDueDates(cash, rent.copy(type = TransactionType.INCOME), rent.copy(isPaused = true))).isFalse()
        assertThat(hasDueDates(cash, rent.copy(endDate = 1, nextIndex = 1))).isFalse()
    }
}

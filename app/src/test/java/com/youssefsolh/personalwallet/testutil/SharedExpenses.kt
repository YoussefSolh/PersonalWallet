package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import com.youssefsolh.personalwallet.domain.repository.PersonDebtRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf

/** For a test in which nobody shares an expense. */
fun noSharing(): SharedExpenseUseCase = mockk {
    coEvery { people() } returns emptyList()
    coEvery { debtsOf(any()) } returns emptyList()
    coEvery { nameOfExpense(any()) } returns null
}

/** For a test in which nobody owes anything. */
fun noDebts(): PersonDebtRepository = mockk {
    coEvery { getAll() } returns flowOf(emptyList())
    coEvery { getOfExpense(any(), any()) } returns emptyList()
}

fun InMemoryWalletStore.sharedExpense(categories: CategoryRepository = mockk()): SharedExpenseUseCase {
    val updater = WalletBalanceUpdater(walletRepository, currencyRepository)
    return SharedExpenseUseCase(
        personDebtRepository, transactionRepository, currencyRepository, categories, updater,
        AddTransactionUseCase(transactionRepository, updater, runner, debitCards),
        UpdateTransactionUseCase(transactionRepository, updater, runner),
        DeleteTransactionUseCase(transactionRepository, updater, runner),
        UndoDeleteTransactionUseCase(transactionRepository, updater, runner),
        runner
    )
}

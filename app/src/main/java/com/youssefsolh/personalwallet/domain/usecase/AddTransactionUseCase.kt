package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import javax.inject.Inject

class AddTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(transaction: Transaction): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val toSave = balanceUpdater.prepare(transaction).requireStorable()
            transactionRepository.insertTransaction(toSave)
            balanceUpdater.apply(toSave)
        }
    }
}

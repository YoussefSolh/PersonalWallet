package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import java.math.BigDecimal
import javax.inject.Inject

class AddTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    /** [fee] is what a transfer cost, in the currency of the wallet it leaves. Zero is the same as none. */
    suspend operator fun invoke(transaction: Transaction, fee: BigDecimal? = null): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val toSave = balanceUpdater.prepare(transaction).requireStorable()
            transactionRepository.insertTransaction(toSave)
            balanceUpdater.withoutOverdrawingGoals(toSave) { balanceUpdater.apply(toSave) }
            // Found at the bank together with its transfer
            if (fee != null && fee.signum() > 0) fees.add(toSave, fee, isChecked = toSave.isChecked)
        }
    }
}

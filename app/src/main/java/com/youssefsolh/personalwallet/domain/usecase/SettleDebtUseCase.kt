package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.util.UUID
import javax.inject.Inject

class SettleDebtUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner
) {
    suspend operator fun invoke(debt: Transaction): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            // What is stored counts, not what the screen last saw: a second tap must not move
            // the money back twice, and a deleted debt must not move any
            val debtTransaction = transactionRepository.getTransactionById(debt.id)
                ?.takeIf { it.isDebt && !it.debtSettled }
                ?: throw DomainException(DomainError.DEBT_NOT_OPEN, "This debt was settled or deleted")

            // Create reverse transfer to settle the debt. Swapping the legs of the
            // original transfer returns exactly what was moved in each currency.
            // If the wallet that owes the money was deleted, nothing tells the currency it was in
            // any more. Then both legs are what comes back, in the currency it was lent in.
            val owing = debtTransaction.toWalletId?.let { walletRepository.getWalletById(it) }
            val settlementTransaction = Transaction(
                id = UUID.randomUUID().toString(),
                amount = debtTransaction.destinationAmount?.takeIf { owing != null } ?: debtTransaction.amount,
                originalCurrency = debtTransaction.originalCurrency,
                destinationAmount = debtTransaction.amount,
                type = TransactionType.TRANSFER,
                // The category marks it as a settlement; the screens add the wording
                description = debtTransaction.description,
                categoryId = SystemCategories.SETTLEMENT,
                fromWalletId = debtTransaction.toWalletId,
                toWalletId = debtTransaction.fromWalletId,
                isDebt = false,
                debtSettled = false,
                relatedTransactionId = debtTransaction.id
            )

            // Only mark the debt settled if the settlement was recorded
            addTransactionUseCase(settlementTransaction).getOrThrow()

            transactionRepository.settleDebt(
                debtTransactionId = debtTransaction.id,
                settlementTransactionId = settlementTransaction.id
            )
        }
    }
}

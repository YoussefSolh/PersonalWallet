package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import javax.inject.Inject

class GetTransactionByIdUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository
) {
    suspend operator fun invoke(id: String): Transaction? {
        return transactionRepository.getTransactionById(id)
    }

    /** What this transfer cost, as the expense it is stored as. Null when it cost nothing. */
    suspend fun feeOf(transferId: String): Transaction? = transactionRepository.findFeeOf(transferId)
}

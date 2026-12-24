package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** What belongs to a transaction: the fee of a transfer, and the transfer of a fee. */
class FindFeeOrTransferUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val listTransactions: ListTransactionsUseCase
) {
    /** Null when nothing does. */
    suspend operator fun invoke(transaction: Transaction): ListedTransaction? {
        val id = when {
            transaction.isTransferFee -> transaction.relatedTransactionId
            transaction.type == TransactionType.TRANSFER -> transactionRepository.findFeeOf(transaction.id)?.id
            else -> null
        } ?: return null
        // Both are always of the same moment
        val sameMoment = TransactionFilter(start = transaction.timestamp, end = transaction.timestamp)
        return listTransactions(sameMoment).first().rows.firstOrNull { it.id == id }
    }
}

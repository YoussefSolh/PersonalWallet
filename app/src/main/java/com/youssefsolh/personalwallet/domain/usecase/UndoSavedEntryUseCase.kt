package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** A transaction that has just been saved, with what it takes to undo that. */
data class SavedEntry(
    /** As it is stored now. */
    val transaction: Transaction,
    /** As it was stored before; null when it is new. */
    val previous: Transaction? = null,
    /** The fee it had before. */
    val previousFee: Transaction? = null,
    /** The interest that was settled with it. */
    val answered: AnsweredInterest? = null
)

/**
 * Takes back what was just saved, so that every balance is what it was before.
 *
 * A changed transaction is not changed back but put back the way it was stored. Changing it back
 * would convert the amounts anew, and what is rounded twice does not always arrive where it began.
 */
class UndoSavedEntryUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val deleteTransactionUseCase: DeleteTransactionUseCase,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    suspend operator fun invoke(saved: SavedEntry): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val stored = transactionRepository.getTransactionById(saved.transaction.id)
            val previous = saved.previous
            when {
                previous != null -> {
                    if (stored == null || stored.updatedAt != saved.transaction.updatedAt) {
                        throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "It was changed again or deleted")
                    }
                    val movesBack = previous.fromWalletId != stored.fromWalletId || previous.toWalletId != stored.toWalletId
                    if (movesBack && !balanceUpdater.canReturn(previous)) {
                        throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "Its wallet was deleted, or has another currency by now")
                    }
                    fees.of(stored)?.let { fees.delete(it) }
                    balanceUpdater.withoutOverdrawingGoals(stored, previous) {
                        balanceUpdater.reverse(stored)
                        transactionRepository.updateTransaction(previous)
                        balanceUpdater.apply(previous)
                    }
                    saved.previousFee?.let { fees.putBack(it) }
                }
                // Deleted in the meantime: then there is nothing left to undo
                stored != null -> deleteTransactionUseCase(stored).onFailure { throw it }
            }
            saved.answered?.let { balanceUpdater.askForInterest(it) }
        }
    }
}

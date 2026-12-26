package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** Takes back [AnswerBillUseCase.add]: the transaction goes, and the app asks about the bill again. */
class UndoAddedBillUseCase @Inject constructor(
    private val answerBill: AnswerBillUseCase,
    private val undoSavedEntry: UndoSavedEntryUseCase,
    private val transactionRunner: TransactionRunner,
    private val owner: RuleOwner = RuleOwner.None
) {
    /** Returns false, and changes nothing, when the bill has been answered again since. */
    suspend operator fun invoke(ruleId: String, index: Int, added: Transaction, now: Long): Result<Boolean> = resultOf {
        transactionRunner.runInTransaction {
            // For the rule an answer is an answer: it goes back to the same date as after a skip
            val isOpenAgain = answerBill.undoSkip(ruleId, index, now).getOrThrow()
            if (isOpenAgain && !owner.takeBack(added)) undoSavedEntry(SavedEntry(added)).getOrThrow()
            isOpenAgain
        }
    }
}

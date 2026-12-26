package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.debitCardWalletId
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.util.requireStorable
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.repository.TransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import javax.inject.Inject

class AddTransactionUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val balanceUpdater: WalletBalanceUpdater,
    private val transactionRunner: TransactionRunner,
    private val debitCardRepository: DebitCardRepository
) {
    private val fees = TransferFees(transactionRepository, balanceUpdater)

    /**
     * [fee] is what a transfer cost, in the currency of the wallet it leaves. Zero is the same as none. [answers] is the
     * interest that the app has asked for with a form: whatever the user made of that, it is settled.
     */
    suspend operator fun invoke(transaction: Transaction, fee: BigDecimal? = null, answers: AnsweredInterest? = null): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            val toSave = balanceUpdater.prepare(transaction).requireStorable()
            transactionRepository.insertTransaction(toSave)
            balanceUpdater.withoutOverdrawingGoals(toSave) { balanceUpdater.apply(toSave) }
            // Found at the bank together with its transfer
            if (fee != null && fee.signum() > 0) fees.add(toSave, fee, isChecked = toSave.isChecked)
            if (answers != null) balanceUpdater.settleInterest(answers)
        }
    }

    /**
     * Adds [transaction], the next one of [rule], and returns it. An instalment gets the tags of the one before, so that a
     * tag finds the whole price of a purchase. A recurring transaction has none of its own.
     *
     * Nobody looks at it, so a debit card that can't be paid with any more is left out.
     */
    suspend fun next(rule: RecurringTransaction, transaction: Transaction): Transaction = transactionRunner.runInTransaction {
        transaction.copy(
            tags = tagsOfInstalmentBefore(rule),
            debitCardId = transaction.debitCardId?.takeIf { canPay(it, transaction.debitCardWalletId) }
        ).also { invoke(it).getOrThrow() }
    }

    private suspend fun canPay(debitCardId: String, walletId: String?): Boolean {
        val card = debitCardRepository.getEvenIfDeleted(debitCardId) ?: return false
        return card.isUsable && card.walletId == walletId && balanceUpdater.canHaveDebitCards(card.walletId)
    }

    private suspend fun tagsOfInstalmentBefore(rule: RecurringTransaction): List<String> {
        if (rule.instalmentTotal == null || rule.nextIndex == 0) return emptyList()
        // It keeps no link to its rule, but it is on the very moment of its date
        val date = rule.dateOf(rule.nextIndex - 1)
        return transactionRepository.search(TransactionFilter(type = rule.type, start = date, end = date)).first()
            .firstOrNull { it.fromWalletId == rule.fromWalletId && it.categoryId == rule.categoryId && it.description == rule.description }
            ?.tags.orEmpty()
    }
}

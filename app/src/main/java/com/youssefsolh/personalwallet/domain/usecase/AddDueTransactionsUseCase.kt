package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.toTransaction
import com.youssefsolh.personalwallet.domain.repository.DailyWorkStore
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.resultOf
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Adds the transactions of recurring rules that have come due, one for every date passed
 * since the last time. Runs when the app comes to the front, and once a day while it is closed.
 * A bill that asks first is left to [AnswerBillUseCase].
 *
 * Adding a transaction and counting it on its rule happen together or not at all, and the
 * rule is read again each time, so running this twice at once cannot add anything twice.
 *
 * A rule that has fallen too far behind (see [BacklogRule]) is paused and adds nothing, and so
 * is one whose wallet is gone or whose transfer cannot be converted. When the user lets it go
 * on, the dates that have passed are left out.
 *
 * Dates wait for the user, like those of a bill, while there is too little in the savings goal that
 * the money comes out of, and all of them do after a long time without this work, see [DailyWorkTimes].
 */
class AddDueTransactionsUseCase @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository,
    private val addTransactionUseCase: AddTransactionUseCase,
    private val transactionRunner: TransactionRunner,
    private val dailyWork: DailyWorkStore
) {
    /**
     * Returns how many transactions were added, or the first failure. A rule that fails
     * does not keep the others from being dealt with. [onAdded] is told each one.
     */
    suspend operator fun invoke(now: Long, onAdded: (Transaction) -> Unit = {}): Result<Int> = resultOf {
        val work = dailyWork.times.first()
        val rules = recurringRepository.getAll().first()
        if (work.isLongAgo(now)) {
            val seen = work.withGapSeen(now)
            if (seen != work) dailyWork.save(seen)
            if (rules.any { !it.asksFirst && it.isDue(now) }) return@resultOf 0
        }
        // The next look counts from here, also when a rule fails: that has nothing to do with the clock
        dailyWork.save(dailyWork.times.first().copy(last = now))

        var added = 0
        var failure: Throwable? = null
        for (rule in rules) {
            resultOf {
                while (added < MAX_PER_RUN) {
                    val transaction = addNext(rule.id, now) ?: break
                    added++
                    onAdded(transaction)
                }
            }.recoverCatching { e ->
                if ((e as? DomainException)?.error != DomainError.NO_RATE_FOR_TRANSFER) throw e
                pause(rule.id, now)
            }.onFailure { failure = failure ?: it }
        }
        failure?.let { throw it }
        added
    }

    /** Adds the next transaction of the rule if it is due, and returns it. */
    private suspend fun addNext(ruleId: String, now: Long): Transaction? = transactionRunner.runInTransaction {
        val rule = recurringRepository.getById(ruleId)
        // What belongs to a loan is booked there, and only when the user says so
        if (rule == null || rule.asksFirst || rule.categoryId in SystemCategories.bookedElsewhereIds || !rule.isDue(now)) return@runInTransaction null

        if (!walletsExist(rule) || BacklogRule.isTooLong(rule.startDate, rule.frequency, rule.nextIndex, now, rule.endDate)) {
            // Nowhere to book it, or a flood. The rule stays, so the user can put it right
            pause(rule.id, now)
            return@runInTransaction null
        }
        if (rule.lacksMoneyIn(rule.fromWalletId?.let { walletRepository.getWalletById(it) })) return@runInTransaction null
        val transaction = addTransactionUseCase.next(rule, rule.toTransaction(now))
        recurringRepository.update(rule.copy(nextIndex = rule.nextIndex + 1, updatedAt = now))
        transaction
    }

    private suspend fun pause(ruleId: String, now: Long) = transactionRunner.runInTransaction {
        recurringRepository.getById(ruleId)?.let { recurringRepository.update(it.copy(isPaused = true, updatedAt = now)) }
    }

    private suspend fun walletsExist(rule: RecurringTransaction): Boolean =
        listOfNotNull(rule.fromWalletId, rule.toWalletId).all { walletRepository.getWalletById(it) != null }

    private companion object {
        /** For all rules together, so that a start stays quick. The rest follows next time. */
        const val MAX_PER_RUN = 1_000
    }
}

/**
 * How many dates a rule may have to catch up on. A daily rule reaches the limit when the app
 * has not been opened for almost three years. More than that is a slip in the calendar or
 * comes from a backup somebody else has made, and would bury the history and the balance.
 */
object BacklogRule {
    const val MAX_DATES = 1_000

    /**
     * Whether more than [MAX_DATES] dates have come due by [now], from number [nextIndex] on. A rule
     * that ends has no more after its [endDate].
     */
    fun isTooLong(startDate: Long, frequency: RecurrenceFrequency, nextIndex: Int, now: Long, endDate: Long? = null): Boolean =
        Recurrence.date(startDate, frequency, nextIndex + MAX_DATES) <= minOf(now, endDate ?: now)
}

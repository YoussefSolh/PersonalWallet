package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import java.math.BigDecimal
import kotlinx.coroutines.flow.Flow

/**
 * A record that asks for its payments with a recurring transaction, but books them in its own way: a loan makes two
 * transactions out of one payment. Whoever answers a date of a rule asks here first. Everything runs inside the
 * transaction of the caller.
 */
interface RuleOwner {
    fun owns(rule: RecurringTransaction): Boolean

    /** Books the next date of the [rule], and returns what stands for it in a message: the whole [amount]. The caller counts the date. */
    suspend fun book(rule: RecurringTransaction, amount: BigDecimal, date: Long, now: Long): Transaction

    /** Takes back what [book] has done. False when [added] is not from here. */
    suspend fun takeBack(added: Transaction): Boolean

    /** The [rule] has gone one date on or back, and what comes next may be different. */
    suspend fun onMoved(rule: RecurringTransaction, now: Long)

    /** The same rules, with what each date of those from here will cost, for looking ahead. */
    fun withPlans(rules: Flow<List<RecurringTransaction>>): Flow<List<RecurringTransaction>>

    /** Nobody has rules of their own. Only for tests that are not about any. */
    object None : RuleOwner {
        override fun owns(rule: RecurringTransaction) = false
        override suspend fun book(rule: RecurringTransaction, amount: BigDecimal, date: Long, now: Long) = error("Nobody owns this rule")
        override suspend fun takeBack(added: Transaction) = false
        override suspend fun onMoved(rule: RecurringTransaction, now: Long) = Unit
        override fun withPlans(rules: Flow<List<RecurringTransaction>>) = rules
    }
}

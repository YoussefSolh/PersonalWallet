package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import kotlinx.coroutines.flow.Flow

interface PersonDebtRepository {
    /** All debts with people, settled ones included, newest first. As everywhere here, without the deleted ones. */
    suspend fun getAll(): Flow<List<PersonDebtWithPayments>>
    suspend fun getById(id: String): PersonDebtWithPayments?

    /** The debts that came from a shared expense: those that are there, or those that were deleted with it. */
    suspend fun getOfExpense(expenseId: String, deleted: Boolean = false): List<PersonDebtWithPayments>

    /**
     * Deletes all debts of a shared expense, or puts all of them back. Their payments stay with them. [time] should be the
     * one that the expense gets, so that all of it is deleted for good on the same day.
     */
    suspend fun markOfExpense(expenseId: String, isDeleted: Boolean, time: Long)
    suspend fun insertDebt(debt: PersonDebt)
    suspend fun updateDebt(debt: PersonDebt)

    /**
     * Deletes the debt with its payments and photos, for good. What was set off against another debt goes there as well: as
     * much is open again.
     */
    suspend fun deleteDebt(id: String)
    suspend fun insertPayment(payment: DebtPayment)

    /** The payment that this one was set off with, also when its debt is deleted. Null when there is none. */
    suspend fun getOtherHalf(payment: DebtPayment): DebtPayment?
    suspend fun deletePayment(id: String)
}

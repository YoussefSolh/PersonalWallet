package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.LoanEntity
import com.youssefsolh.personalwallet.data.local.entity.LoanPaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans WHERE userId = :userId AND isDeleted = 0 ORDER BY createdAt, id")
    fun getLoans(userId: String): Flow<List<LoanEntity>>

    /** Of deleted loans too. */
    @Query("SELECT * FROM loan_payments WHERE userId = :userId ORDER BY day, createdAt, id")
    fun getPayments(userId: String): Flow<List<LoanPaymentEntity>>

    @Query("SELECT * FROM loans WHERE id = :id AND userId = :userId AND isDeleted = 0")
    suspend fun getLoan(id: String, userId: String): LoanEntity?

    @Query("SELECT * FROM loans WHERE recurringId = :ruleId AND userId = :userId AND isDeleted = 0 LIMIT 1")
    suspend fun getLoanOfRule(ruleId: String, userId: String): LoanEntity?

    /** The loan that [transactionId] brought into a wallet, or paid back, or was the interest of. */
    @Query("""
        SELECT * FROM loans WHERE userId = :userId AND isDeleted = 0 AND (
            receivedTransactionId = :transactionId
            OR id IN (SELECT loanId FROM loan_payments WHERE transactionId = :transactionId)
            OR id IN (SELECT loanId FROM loan_payments WHERE interestTransactionId = :transactionId)
        ) LIMIT 1
    """)
    suspend fun getLoanWith(transactionId: String, userId: String): LoanEntity?

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId AND userId = :userId ORDER BY day, createdAt, id")
    suspend fun getPaymentsOf(loanId: String, userId: String): List<LoanPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLoan(loan: LoanEntity)

    @Update
    suspend fun updateLoan(loan: LoanEntity)

    /** So that a copy notices what has changed below a loan, and what is gone. */
    @Query("UPDATE loans SET updatedAt = :time WHERE id = :id AND userId = :userId")
    suspend fun markChanged(id: String, userId: String, time: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<LoanPaymentEntity>)

    @Query("DELETE FROM loan_payments WHERE id = :id AND userId = :userId")
    suspend fun deletePayment(id: String, userId: String)

    /** Of every owner: those that were deleted before [deletedBefore]. Their payments are left to [deletePaymentsWithoutLoan]. */
    @Query("DELETE FROM loans WHERE isDeleted = 1 AND updatedAt < :deletedBefore")
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("DELETE FROM loan_payments WHERE loanId NOT IN (SELECT id FROM loans)")
    suspend fun deletePaymentsWithoutLoan()

    @Query("UPDATE loans SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignLoans(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM loans WHERE userId = :userId")
    suspend fun deleteAllLoansForUser(userId: String)

    @Query("UPDATE loan_payments SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignPayments(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM loan_payments WHERE userId = :userId")
    suspend fun deleteAllPaymentsForUser(userId: String)
}

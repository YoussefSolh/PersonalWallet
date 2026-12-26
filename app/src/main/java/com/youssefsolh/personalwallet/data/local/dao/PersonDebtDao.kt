package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.DebtPaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.PersonDebtEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonDebtDao {
    @Query("SELECT * FROM person_debts WHERE userId = :userId AND isDeleted = 0 ORDER BY date DESC, createdAt DESC")
    fun getDebts(userId: String): Flow<List<PersonDebtEntity>>

    /** Of deleted debts too. */
    @Query("SELECT * FROM debt_payments WHERE userId = :userId ORDER BY date DESC, createdAt DESC")
    fun getPayments(userId: String): Flow<List<DebtPaymentEntity>>

    @Query("SELECT * FROM person_debts WHERE id = :id AND userId = :userId AND isDeleted = 0")
    suspend fun getDebt(id: String, userId: String): PersonDebtEntity?

    @Query("SELECT * FROM person_debts WHERE expenseId = :expenseId AND userId = :userId AND isDeleted = :isDeleted ORDER BY createdAt, id")
    suspend fun getDebtsOfExpense(expenseId: String, userId: String, isDeleted: Boolean): List<PersonDebtEntity>

    @Query("UPDATE person_debts SET isDeleted = :isDeleted, updatedAt = :time WHERE expenseId = :expenseId AND userId = :userId AND isDeleted <> :isDeleted")
    suspend fun markDebtsOfExpense(expenseId: String, userId: String, isDeleted: Boolean, time: Long)

    /**
     * Of every owner: those that were deleted before [deletedBefore], and those that nothing can bring back, because their
     * expense was deleted for good. Their payments are left to [deletePaymentsWithoutDebt].
     */
    @Query("""
        DELETE FROM person_debts
        WHERE isDeleted = 1 AND (updatedAt < :deletedBefore OR expenseId NOT IN (SELECT id FROM transactions))
    """)
    suspend fun deleteForGood(deletedBefore: Long): Int

    @Query("DELETE FROM debt_payments WHERE debtId NOT IN (SELECT id FROM person_debts)")
    suspend fun deletePaymentsWithoutDebt()

    @Query("SELECT * FROM debt_payments WHERE debtId = :debtId AND userId = :userId ORDER BY date DESC, createdAt DESC")
    suspend fun getPaymentsOf(debtId: String, userId: String): List<DebtPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebt(debt: PersonDebtEntity)

    @Update
    suspend fun updateDebt(debt: PersonDebtEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: DebtPaymentEntity)

    @Query("DELETE FROM person_debts WHERE id = :id AND userId = :userId")
    suspend fun deleteDebt(id: String, userId: String)

    @Query("DELETE FROM debt_payments WHERE debtId = :debtId AND userId = :userId")
    suspend fun deletePaymentsOf(debtId: String, userId: String)

    @Query("DELETE FROM attachments WHERE recordId = :debtId AND userId = :userId")
    suspend fun deletePhotosOf(debtId: String, userId: String)

    @Query("DELETE FROM debt_payments WHERE id = :id AND userId = :userId")
    suspend fun deletePayment(id: String, userId: String)

    @Query("UPDATE person_debts SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignDebts(fromUserIds: List<String>, toUserId: String): Int

    @Query("UPDATE debt_payments SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignPayments(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM person_debts WHERE userId = :userId")
    suspend fun deleteAllDebtsForUser(userId: String)

    @Query("DELETE FROM debt_payments WHERE userId = :userId")
    suspend fun deleteAllPaymentsForUser(userId: String)
}

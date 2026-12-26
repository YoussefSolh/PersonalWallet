package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.youssefsolh.personalwallet.data.local.entity.DebtPaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.PersonDebtEntity
import kotlinx.coroutines.flow.Flow

/**
 * What was set off counts as long as the debt with the other half is there. When that is deleted with its expense, as much is
 * open here again, and once it comes back this is paid again. Nothing has to be changed for that.
 */
private const val COUNTS = """
    (p.setOffId IS NULL OR EXISTS (
        SELECT 1 FROM debt_payments AS o JOIN person_debts AS d ON d.id = o.debtId
        WHERE o.setOffId = p.setOffId AND o.id <> p.id AND o.userId = p.userId AND d.isDeleted = 0
    ))
"""

@Dao
interface PersonDebtDao {
    @Query("SELECT * FROM person_debts WHERE userId = :userId AND isDeleted = 0 ORDER BY date DESC, createdAt DESC")
    fun getDebts(userId: String): Flow<List<PersonDebtEntity>>

    /** Of deleted debts too. */
    @Query("SELECT p.* FROM debt_payments AS p WHERE p.userId = :userId AND $COUNTS ORDER BY p.date DESC, p.createdAt DESC")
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

    /** After [deletePaymentsWithoutDebt]: the other half went with its debt, for good. */
    @Query("""
        DELETE FROM debt_payments
        WHERE setOffId IN (SELECT setOffId FROM debt_payments WHERE setOffId IS NOT NULL GROUP BY userId, setOffId HAVING COUNT(*) = 1)
    """)
    suspend fun deleteHalvesAlone()

    @Query("SELECT p.* FROM debt_payments AS p WHERE p.debtId = :debtId AND p.userId = :userId AND $COUNTS ORDER BY p.date DESC, p.createdAt DESC")
    suspend fun getPaymentsOf(debtId: String, userId: String): List<DebtPaymentEntity>

    /** Also when it does not count at the moment. */
    @Query("SELECT * FROM debt_payments WHERE setOffId = :setOffId AND id <> :paymentId AND userId = :userId LIMIT 1")
    suspend fun getOtherHalf(setOffId: String, paymentId: String, userId: String): DebtPaymentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebt(debt: PersonDebtEntity)

    @Update
    suspend fun updateDebt(debt: PersonDebtEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: DebtPaymentEntity)

    @Query("DELETE FROM person_debts WHERE id = :id AND userId = :userId")
    suspend fun deleteDebt(id: String, userId: String)

    /** Both halves of all that was set off against this debt. */
    @Query("""
        DELETE FROM debt_payments WHERE userId = :userId
        AND setOffId IN (SELECT setOffId FROM debt_payments WHERE debtId = :debtId AND setOffId IS NOT NULL)
    """)
    suspend fun deleteSetOffsOf(debtId: String, userId: String)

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

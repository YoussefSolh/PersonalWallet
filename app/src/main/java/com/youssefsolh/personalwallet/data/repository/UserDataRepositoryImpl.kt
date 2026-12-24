package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserDataRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val budgetDao: BudgetDao,
    private val recurringTransactionDao: RecurringTransactionDao,
    private val personDebtDao: PersonDebtDao,
    private val attachmentDao: AttachmentDao
) : UserDataRepository {

    override suspend fun countWallets(userIds: List<String>): Int = walletDao.countWalletsForUsers(userIds)

    override suspend fun hasRecords(userId: String): Boolean =
        countWallets(listOf(userId)) > 0 || personDebtDao.countDebts(userId) > 0

    override suspend fun ownersStartingWith(prefix: String): List<String> = personDebtDao.ownersStartingWith(prefix)

    override suspend fun moveData(fromUserIds: List<String>, toUserId: String) {
        walletDao.reassignUser(fromUserIds, toUserId)
        transactionDao.reassignUser(fromUserIds, toUserId)
        categoryDao.reassignUser(fromUserIds, toUserId)
        budgetDao.deleteBudgetsAlreadySetBy(toUserId, fromUserIds)
        budgetDao.reassignUser(fromUserIds, toUserId)
        recurringTransactionDao.reassignUser(fromUserIds, toUserId)
        personDebtDao.reassignDebts(fromUserIds, toUserId)
        personDebtDao.reassignPayments(fromUserIds, toUserId)
        attachmentDao.reassignUser(fromUserIds, toUserId)
    }

    override suspend fun deleteAllData(userId: String) {
        transactionDao.deleteAllTransactionsForUser(userId)
        walletDao.deleteAllWalletsForUser(userId)
        categoryDao.deleteAllCategoriesForUser(userId)
        budgetDao.deleteAllForUser(userId)
        recurringTransactionDao.deleteAllForUser(userId)
        personDebtDao.deleteAllDebtsForUser(userId)
        personDebtDao.deleteAllPaymentsForUser(userId)
        attachmentDao.deleteAllForUser(userId)
    }
}

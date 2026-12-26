package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.BelongingDao
import com.youssefsolh.personalwallet.data.local.dao.DebitCardDao
import com.youssefsolh.personalwallet.data.local.dao.LoanDao
import com.youssefsolh.personalwallet.data.local.dao.SavingsCircleDao
import com.youssefsolh.personalwallet.data.local.dao.OwnerDao
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.domain.model.DataUse
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserDataRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val currencyDao: CurrencyDao,
    private val budgetDao: BudgetDao,
    private val recurringTransactionDao: RecurringTransactionDao,
    private val personDebtDao: PersonDebtDao,
    private val attachmentDao: AttachmentDao,
    private val debitCardDao: DebitCardDao,
    private val savingsCircleDao: SavingsCircleDao,
    private val loanDao: LoanDao,
    private val belongingDao: BelongingDao,
    private val ownerDao: OwnerDao
) : UserDataRepository {

    override suspend fun countWallets(owner: String): Int = walletDao.countWallets(owner)

    override suspend fun hasRecords(owner: String): Boolean =
        countWallets(owner) > 0 || ownerDao.hasRecordsWithoutWallet(owner)

    override suspend fun lastChanges(): Map<String, Long> = ownerDao.lastChanges().associate { it.owner to it.lastChange }

    override fun observeUse(owner: String): Flow<DataUse> =
        ownerDao.observeUse(owner, enough = COUNTED_ENTRIES).map { DataUse(it.entries, it.since, isEmpty = !it.holdsData) }

    override suspend fun wasChangedAfter(owner: String, time: Long): Boolean = ownerDao.wasChangedAfter(owner, time)

    override suspend fun ownersOfReplacedData(): List<String> = ownerDao.ownersWith(UserDataRepository.REPLACED_PREFIX)

    override suspend fun moveData(fromOwners: List<String>, toOwner: String) {
        walletDao.reassignUser(fromOwners, toOwner)
        transactionDao.reassignUser(fromOwners, toOwner)
        categoryDao.reassignUser(fromOwners, toOwner)
        budgetDao.deleteBudgetsAlreadySetBy(toOwner, fromOwners)
        budgetDao.reassignUser(fromOwners, toOwner)
        recurringTransactionDao.reassignUser(fromOwners, toOwner)
        personDebtDao.reassignDebts(fromOwners, toOwner)
        personDebtDao.reassignPayments(fromOwners, toOwner)
        attachmentDao.reassignUser(fromOwners, toOwner)
        debitCardDao.reassignUser(fromOwners, toOwner)
        savingsCircleDao.reassignCircles(fromOwners, toOwner)
        savingsCircleDao.reassignMembers(fromOwners, toOwner)
        savingsCircleDao.reassignPayments(fromOwners, toOwner)
        loanDao.reassignLoans(fromOwners, toOwner)
        loanDao.reassignPayments(fromOwners, toOwner)
        belongingDao.reassignBelongings(fromOwners, toOwner)
        belongingDao.reassignValues(fromOwners, toOwner)
    }

    override suspend fun deleteAllData(owner: String) {
        transactionDao.deleteAllTransactionsForUser(owner)
        walletDao.deleteAllWalletsForUser(owner)
        categoryDao.deleteAllCategoriesForUser(owner)
        budgetDao.deleteAllForUser(owner)
        recurringTransactionDao.deleteAllForUser(owner)
        personDebtDao.deleteAllDebtsForUser(owner)
        personDebtDao.deleteAllPaymentsForUser(owner)
        attachmentDao.deleteAllForUser(owner)
        debitCardDao.deleteAllForUser(owner)
        savingsCircleDao.deleteAllCirclesForUser(owner)
        savingsCircleDao.deleteAllMembersForUser(owner)
        savingsCircleDao.deleteAllPaymentsForUser(owner)
        loanDao.deleteAllLoansForUser(owner)
        loanDao.deleteAllPaymentsForUser(owner)
        belongingDao.deleteAllBelongingsForUser(owner)
        belongingDao.deleteAllValuesForUser(owner)
    }

    override suspend fun deleteEverything() {
        lastChanges().keys.forEach { deleteAllData(it) }
        currencyDao.deleteAll()
    }

    private companion object {
        /** Nobody asks whether there are more. Counting all of a long history takes a while. */
        const val COUNTED_ENTRIES = 100
    }
}

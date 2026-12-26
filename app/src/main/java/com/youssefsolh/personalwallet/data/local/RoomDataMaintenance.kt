package com.youssefsolh.personalwallet.data.local

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.util.Log
import androidx.room.withTransaction
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomDataMaintenance @Inject constructor(private val database: WalletDatabase) : DataMaintenance {

    override suspend fun tidyUp(now: Long): Boolean {
        if (!isSound()) {
            // Writing to it could do more harm
            Log.e(TAG, "The database file is damaged")
            return false
        }
        database.withTransaction {
            clearDeleted(now)
            database.attachmentDao().deleteWithoutRecord(addedBefore = now - AttachmentRepository.KEEP_UNSAVED_DAYS * DAY_MILLIS)
        }
        // A query only runs when its first row is asked for, also when it has none
        withContext(Dispatchers.IO) { database.openHelper.writableDatabase.query("PRAGMA optimize").use { it.moveToFirst() } }
        return true
    }

    override suspend fun clearDeleted(now: Long) {
        val deletedBefore = now - DataMaintenance.KEEP_DELETED_DAYS * DAY_MILLIS
        database.withTransaction {
            database.transactionDao().deleteForGood(deletedBefore)
            database.walletDao().emptyDeleted(deletedBefore)
            // After the transactions, which may have been the last ones to need a category or a debit card
            database.categoryDao().deleteForGood(deletedBefore)
            database.debitCardDao().deleteForGood(deletedBefore)
            // And these after them too, each before what is below it
            with(database.personDebtDao()) {
                deleteForGood(deletedBefore)
                deletePaymentsWithoutDebt()
                deleteHalvesAlone()
            }
            with(database.savingsCircleDao()) {
                deleteForGood(deletedBefore)
                deleteMembersWithoutCircle()
                deletePaymentsWithoutCircle()
            }
            with(database.loanDao()) {
                deleteForGood(deletedBefore)
                deletePaymentsWithoutLoan()
            }
            with(database.belongingDao()) {
                deleteForGood(deletedBefore)
                deleteValuesWithoutBelonging()
            }
        }
    }

    /**
     * When all data is deleted, the records are gone, but the file is as large as before, and the statistics
     * that [tidyUp] has SQLite make still hold how many there were, with samples of their ids and dates.
     */
    suspend fun forgetSizes() = withContext(Dispatchers.IO) {
        with(database.openHelper.writableDatabase) {
            execSQL("ANALYZE")
            execSQL("VACUUM")
        }
    }

    private suspend fun isSound(): Boolean = withContext(Dispatchers.IO) {
        try {
            // Once SQLCipher has read a damaged page, it neither reads nor writes anything until the app is
            // started again, so nobody could make a copy any more. Its own check looks at the file without
            // that, and has a line for every damaged page. Where there is no SQLCipher, it has none.
            val damagedPage = firstLine("PRAGMA cipher_integrity_check")
            damagedPage == null && firstLine("PRAGMA quick_check").equals("ok", ignoreCase = true)
        } catch (e: SQLiteDatabaseCorruptException) {
            // Too damaged to even be looked through
            Log.e(TAG, "Checking the database file failed", e)
            false
        }
    }

    private fun firstLine(question: String): String? =
        database.openHelper.writableDatabase.query(question).use { if (it.moveToFirst()) it.getString(0) else null }

    private companion object {
        const val TAG = "DataMaintenance"
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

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
            database.transactionDao().deleteForGood(deletedBefore = now - DataMaintenance.KEEP_DELETED_DAYS * DAY_MILLIS)
            database.attachmentDao().deleteWithoutRecord(addedBefore = now - AttachmentRepository.KEEP_UNSAVED_DAYS * DAY_MILLIS)
        }
        // A query only runs when its first row is asked for, also when it has none
        withContext(Dispatchers.IO) { database.openHelper.writableDatabase.query("PRAGMA optimize").use { it.moveToFirst() } }
        return true
    }

    private suspend fun isSound(): Boolean = withContext(Dispatchers.IO) {
        try {
            val report = database.openHelper.writableDatabase.query("PRAGMA quick_check")
                .use { if (it.moveToFirst()) it.getString(0) else null }
            report.equals("ok", ignoreCase = true)
        } catch (e: SQLiteDatabaseCorruptException) {
            // Too damaged to even be looked through
            Log.e(TAG, "Checking the database file failed", e)
            false
        }
    }

    private companion object {
        const val TAG = "DataMaintenance"
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

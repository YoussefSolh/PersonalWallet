package com.youssefsolh.personalwallet.data.local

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
        database.withTransaction {
            database.transactionDao().deleteForGood(deletedBefore = now - DataMaintenance.KEEP_DELETED_DAYS * DAY_MILLIS)
            database.attachmentDao().deleteWithoutRecord(addedBefore = now - AttachmentRepository.KEEP_UNSAVED_DAYS * DAY_MILLIS)
        }
        return withContext(Dispatchers.IO) {
            val db = database.openHelper.writableDatabase
            val report = db.query("PRAGMA quick_check").use { if (it.moveToFirst()) it.getString(0) else null }
            val isSound = report.equals("ok", ignoreCase = true)
            if (isSound) {
                // A query only runs when its first row is asked for, also when it has none
                db.query("PRAGMA optimize").use { it.moveToFirst() }
            } else {
                Log.e(TAG, "The database file is damaged")
            }
            isSound
        }
    }

    private companion object {
        const val TAG = "DataMaintenance"
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

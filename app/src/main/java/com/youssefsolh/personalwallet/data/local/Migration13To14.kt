package com.youssefsolh.personalwallet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Makes room for the debit card of a recurring transaction. Those that are there have none. */
internal object Migration13To14 : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) =
        db.execSQL("ALTER TABLE recurring_transactions ADD COLUMN debitCardId TEXT")
}

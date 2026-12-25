package com.youssefsolh.personalwallet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Makes room for transactions in several categories, tags, credit cards, instalments and a second rate of a currency.
 * It only adds columns, so nothing that is there changes.
 */
internal object Migration11To12 : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) = listOf(
        "ALTER TABLE transactions ADD COLUMN parts TEXT",
        "ALTER TABLE transactions ADD COLUMN tags TEXT",
        "ALTER TABLE wallets ADD COLUMN creditLimit TEXT",
        "ALTER TABLE wallets ADD COLUMN statementDay INTEGER",
        "ALTER TABLE wallets ADD COLUMN dueDay INTEGER",
        "ALTER TABLE recurring_transactions ADD COLUMN instalmentTotal TEXT",
        "ALTER TABLE currencies ADD COLUMN second_rate TEXT",
        "ALTER TABLE currencies ADD COLUMN uses_second_rate INTEGER NOT NULL DEFAULT 0",
        // Few transactions have either, and these find them without looking at all of them
        "CREATE INDEX IF NOT EXISTS `index_transactions_tags` ON `transactions` (`tags`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_parts` ON `transactions` (`parts`)"
    ).forEach(db::execSQL)
}

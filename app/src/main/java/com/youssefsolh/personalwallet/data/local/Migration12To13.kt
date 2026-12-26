package com.youssefsolh.personalwallet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.youssefsolh.personalwallet.domain.model.DefaultCategories

/**
 * Makes room for kinds of accounts, interest, a low balance, reminders of one card, the bill a card is added with, and
 * debit cards, and adds the category for interest. It only adds, so nothing that is there changes, and every wallet
 * counts as everyday money.
 */
internal object Migration12To13 : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "ALTER TABLE wallets ADD COLUMN accountType TEXT",
            "ALTER TABLE wallets ADD COLUMN interestRate TEXT",
            "ALTER TABLE wallets ADD COLUMN interestEvery TEXT",
            "ALTER TABLE wallets ADD COLUMN interestDay INTEGER",
            "ALTER TABLE wallets ADD COLUMN interestMonth INTEGER",
            "ALTER TABLE wallets ADD COLUMN interestSettledUntil INTEGER",
            "ALTER TABLE wallets ADD COLUMN isEveryday INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE wallets ADD COLUMN lowBalance TEXT",
            "ALTER TABLE wallets ADD COLUMN cardReminders TEXT",
            "ALTER TABLE wallets ADD COLUMN openingOnBill TEXT",
            "ALTER TABLE transactions ADD COLUMN debitCardId TEXT",
            "CREATE INDEX IF NOT EXISTS `index_transactions_debitCardId` ON `transactions` (`debitCardId`)",
            """
            CREATE TABLE IF NOT EXISTS `debit_cards` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `walletId` TEXT NOT NULL, `name` TEXT NOT NULL,
                `expiry` INTEGER, `isActive` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            "CREATE INDEX IF NOT EXISTS `index_debit_cards_userId` ON `debit_cards` (`userId`)"
        ).forEach(db::execSQL)
        val now = System.currentTimeMillis()
        val interest = DefaultCategories.getDefaultCategories().first { it.id == DefaultCategories.INTEREST }
        db.execSQL(
            """
            INSERT OR IGNORE INTO categories
            (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
            VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
            """,
            arrayOf<Any>(interest.id, interest.name, interest.icon, interest.color, interest.type.name, now, now)
        )
    }
}

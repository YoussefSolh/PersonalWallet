package com.youssefsolh.personalwallet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import java.math.BigDecimal

/**
 * Stores the starting balance of each wallet, so that a balance can be checked against its
 * history, and makes room for savings goals, subcategories, budgets with other periods, bills
 * that ask first, imports and photos. New indices keep a long history quick.
 */
internal object Migration10To11 : Migration(10, 11) {

    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "ALTER TABLE wallets ADD COLUMN openingBalance TEXT NOT NULL DEFAULT '0'",
            "ALTER TABLE wallets ADD COLUMN kind TEXT NOT NULL DEFAULT 'NORMAL'",
            "ALTER TABLE wallets ADD COLUMN goalAmount TEXT",
            "ALTER TABLE wallets ADD COLUMN goalDate INTEGER",
            "ALTER TABLE wallets ADD COLUMN isInTotal INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE categories ADD COLUMN parentId TEXT",
            "ALTER TABLE currencies ADD COLUMN decimals INTEGER NOT NULL DEFAULT 2",
            "ALTER TABLE budgets ADD COLUMN period TEXT NOT NULL DEFAULT 'MONTH'",
            "ALTER TABLE budgets ADD COLUMN startDate INTEGER",
            "ALTER TABLE budgets ADD COLUMN carriesOver INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE recurring_transactions ADD COLUMN endDate INTEGER",
            "ALTER TABLE recurring_transactions ADD COLUMN asksFirst INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE transactions ADD COLUMN importId TEXT",
            "ALTER TABLE transactions ADD COLUMN isChecked INTEGER NOT NULL DEFAULT 0",
            """
            CREATE TABLE IF NOT EXISTS `attachments` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `recordId` TEXT NOT NULL,
                `fileName` TEXT NOT NULL, `fileKey` TEXT NOT NULL, `checksum` TEXT NOT NULL, `size` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            "CREATE INDEX IF NOT EXISTS `index_attachments_userId` ON `attachments` (`userId`)",
            "CREATE INDEX IF NOT EXISTS `index_attachments_recordId` ON `attachments` (`recordId`)",
            // The entries of a wallet are wanted in the order of their time
            "DROP INDEX IF EXISTS `index_transactions_fromWalletId`",
            "DROP INDEX IF EXISTS `index_transactions_toWalletId`",
            "CREATE INDEX IF NOT EXISTS `index_transactions_fromWalletId_timestamp` ON `transactions` (`fromWalletId`, `timestamp`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_toWalletId_timestamp` ON `transactions` (`toWalletId`, `timestamp`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_relatedTransactionId` ON `transactions` (`relatedTransactionId`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_importId` ON `transactions` (`importId`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_isDebt` ON `transactions` (`isDebt`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_updatedAt` ON `transactions` (`updatedAt`)"
        ).forEach(db::execSQL)
        setCurrencyDecimals(db)
        setOpeningBalances(db)
        returnBuiltInCategories(db)
    }

    private fun setCurrencyDecimals(db: SupportSQLiteDatabase) {
        val codes = db.query("SELECT code FROM currencies").use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        codes.forEach { code ->
            db.execSQL("UPDATE currencies SET decimals = ? WHERE code = ?", arrayOf<Any>(CurrencyDecimals.of(code), code))
        }
    }

    /**
     * The built-in categories belong to nobody. Before there were releases, a restore gave them to
     * whoever restored, and since then they go wherever the data of that owner goes: they are set
     * aside with it by the next restore, and deleted with it.
     */
    private fun returnBuiltInCategories(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE categories SET userId = 'default' WHERE isDefault = 1")
        val now = System.currentTimeMillis()
        (DefaultCategories.getDefaultCategories() + SystemCategories.all()).forEach { category ->
            db.execSQL(
                """
                INSERT OR IGNORE INTO categories
                (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
                """,
                arrayOf<Any>(category.id, category.name, category.icon, category.color, category.type.name, now, now)
            )
        }
    }

    /** The starting balance is what the transactions leave unexplained. Added up exactly, which SQL can't do. */
    private fun setOpeningBalances(db: SupportSQLiteDatabase) {
        val unexplained = db.query("SELECT id, balance FROM wallets").use { rows ->
            buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.decimal(1)) }
        }.toMutableMap()
        fun take(walletId: String?, change: BigDecimal) {
            unexplained[walletId ?: return]?.let { unexplained[walletId] = it - change }
        }
        db.query(
            "SELECT type, amount, destination_amount, fromWalletId, toWalletId FROM transactions WHERE isDeleted = 0"
        ).use { rows ->
            while (rows.moveToNext()) {
                val type = rows.getString(0)
                val amount = rows.decimal(1)
                val credited = if (type == "TRANSFER" && !rows.isNull(2)) rows.decimal(2) else amount
                if (type != "INCOME") take(rows.getString(3), amount.negate())
                if (type != "EXPENSE") take(rows.getString(4), credited)
            }
        }
        unexplained.forEach { (id, opening) ->
            db.execSQL("UPDATE wallets SET openingBalance = ? WHERE id = ?", arrayOf(opening.toPlainString(), id))
        }
    }

    private fun android.database.Cursor.decimal(column: Int): BigDecimal =
        getString(column)?.toBigDecimalOrNull() ?: BigDecimal.ZERO
}

package com.youssefsolh.personalwallet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.youssefsolh.personalwallet.domain.model.SystemCategories

/**
 * Makes room for subscriptions, expenses shared with friends, both halves of what was set off between debts, savings circles, loans, belongings, and the day up to which a
 * wallet was compared with the bank, and adds the categories for money that goes into a circle or a loan and comes out of it.
 * It only adds, so nothing that is there changes.
 */
internal object Migration14To15 : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "ALTER TABLE wallets ADD COLUMN checkedUntil INTEGER",
            "ALTER TABLE transactions ADD COLUMN sharedTotal TEXT",
            "ALTER TABLE recurring_transactions ADD COLUMN isSubscription INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE recurring_transactions ADD COLUMN trialEndsOn INTEGER",
            "ALTER TABLE recurring_transactions ADD COLUMN previousAmount TEXT",
            "ALTER TABLE recurring_transactions ADD COLUMN amountChangedOn INTEGER",
            "ALTER TABLE person_debts ADD COLUMN expenseId TEXT",
            "ALTER TABLE person_debts ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0",
            "CREATE INDEX IF NOT EXISTS `index_person_debts_expenseId` ON `person_debts` (`expenseId`)",
            "ALTER TABLE debt_payments ADD COLUMN setOffId TEXT",
            "CREATE INDEX IF NOT EXISTS `index_debt_payments_setOffId` ON `debt_payments` (`setOffId`)",
            """
            CREATE TABLE IF NOT EXISTS `savings_circles` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `currency` TEXT NOT NULL,
                `contribution` TEXT NOT NULL, `frequency` TEXT NOT NULL, `startDay` INTEGER NOT NULL, `rounds` INTEGER NOT NULL,
                `isOrganiser` INTEGER NOT NULL, `walletId` TEXT, `note` TEXT NOT NULL, `closedDay` INTEGER, `settledDay` INTEGER,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `circle_members` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `circleId` TEXT NOT NULL, `name` TEXT NOT NULL,
                `isMe` INTEGER NOT NULL, `place` INTEGER, `isHalf` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `circle_payments` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `circleId` TEXT NOT NULL, `memberId` TEXT NOT NULL,
                `round` INTEGER NOT NULL, `direction` TEXT NOT NULL, `amount` TEXT NOT NULL, `day` INTEGER NOT NULL,
                `transactionId` TEXT, `method` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `loans` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `lender` TEXT NOT NULL, `currency` TEXT NOT NULL,
                `note` TEXT NOT NULL, `borrowed` TEXT, `owedAtStart` TEXT NOT NULL, `startedOn` INTEGER NOT NULL,
                `firstDueDay` INTEGER NOT NULL, `kind` TEXT NOT NULL, `ratePerYear` TEXT NOT NULL, `isRateEstimated` INTEGER NOT NULL,
                `payment` TEXT NOT NULL, `numberOfPayments` INTEGER, `walletId` TEXT, `recurringId` TEXT, `receivedTransactionId` TEXT,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `loan_payments` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `loanId` TEXT NOT NULL, `day` INTEGER NOT NULL, `dueDay` INTEGER,
                `principal` TEXT NOT NULL, `interest` TEXT NOT NULL, `extra` TEXT NOT NULL, `transactionId` TEXT,
                `interestTransactionId` TEXT, `isCorrection` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `belongings` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `currency` TEXT NOT NULL,
                `note` TEXT NOT NULL, `quantity` TEXT, `unit` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                `isDeleted` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS `belonging_values` (
                `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `belongingId` TEXT NOT NULL, `day` INTEGER NOT NULL,
                `value` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """
        ).forEach(db::execSQL)
        INDICES.forEach { (table, columns) ->
            columns.forEach { db.execSQL("CREATE INDEX IF NOT EXISTS `index_${table}_$it` ON `$table` (`$it`)") }
        }
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_belonging_values_belongingId_day` ON `belonging_values` (`belongingId`, `day`)")
        val now = System.currentTimeMillis()
        SystemCategories.all().filter { it.id in SystemCategories.circleIds || it.id in SystemCategories.loanIds }.forEach { category ->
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

    private val INDICES = listOf(
        "savings_circles" to listOf("userId"),
        "circle_members" to listOf("userId", "circleId"),
        "circle_payments" to listOf("userId", "circleId", "transactionId"),
        "loans" to listOf("userId"),
        "loan_payments" to listOf("userId", "loanId", "transactionId", "interestTransactionId"),
        "belongings" to listOf("userId"),
        "belonging_values" to listOf("userId")
    )
}

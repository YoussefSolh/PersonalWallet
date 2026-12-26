package com.youssefsolh.personalwallet.data.local

import com.youssefsolh.personalwallet.data.local.entity.DebtPaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.PersonDebtEntity
import com.youssefsolh.personalwallet.data.local.dao.PersonDebtDao
import com.youssefsolh.personalwallet.data.local.entity.RecurringTransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.BudgetEntity
import com.youssefsolh.personalwallet.data.local.dao.RecurringTransactionDao
import com.youssefsolh.personalwallet.data.local.dao.TagDao
import com.youssefsolh.personalwallet.data.local.dao.BudgetDao
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context
import android.util.Log
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.dao.BelongingDao
import com.youssefsolh.personalwallet.data.local.dao.CategoryDao
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.EntryHistoryDao
import com.youssefsolh.personalwallet.data.local.dao.ExportDao
import com.youssefsolh.personalwallet.data.local.dao.ImportDao
import com.youssefsolh.personalwallet.data.local.dao.OwnerDao
import com.youssefsolh.personalwallet.data.local.dao.DebitCardDao
import com.youssefsolh.personalwallet.data.local.dao.LoanDao
import com.youssefsolh.personalwallet.data.local.dao.SavingsCircleDao
import com.youssefsolh.personalwallet.data.local.dao.TransactionDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.AttachmentEntity
import com.youssefsolh.personalwallet.data.local.entity.BelongingEntity
import com.youssefsolh.personalwallet.data.local.entity.BelongingValueEntity
import com.youssefsolh.personalwallet.data.local.entity.CategoryEntity
import com.youssefsolh.personalwallet.data.local.entity.CircleMemberEntity
import com.youssefsolh.personalwallet.data.local.entity.CirclePaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.CurrencyEntity
import com.youssefsolh.personalwallet.data.local.entity.DebitCardEntity
import com.youssefsolh.personalwallet.data.local.entity.LoanEntity
import com.youssefsolh.personalwallet.data.local.entity.LoanPaymentEntity
import com.youssefsolh.personalwallet.data.local.entity.SavingsCircleEntity
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletEntity
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        WalletEntity::class,
        TransactionEntity::class,
        CategoryEntity::class,
        CurrencyEntity::class,
        BudgetEntity::class,
        RecurringTransactionEntity::class,
        PersonDebtEntity::class,
        DebtPaymentEntity::class,
        AttachmentEntity::class,
        DebitCardEntity::class,
        SavingsCircleEntity::class,
        CircleMemberEntity::class,
        CirclePaymentEntity::class,
        LoanEntity::class,
        LoanPaymentEntity::class,
        BelongingEntity::class,
        BelongingValueEntity::class
    ],
    version = WalletDatabase.VERSION,
    exportSchema = true
)
abstract class WalletDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringTransactionDao(): RecurringTransactionDao
    abstract fun personDebtDao(): PersonDebtDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun importDao(): ImportDao
    abstract fun exportDao(): ExportDao
    abstract fun entryHistoryDao(): EntryHistoryDao
    abstract fun ownerDao(): OwnerDao
    abstract fun tagDao(): TagDao
    abstract fun debitCardDao(): DebitCardDao
    abstract fun savingsCircleDao(): SavingsCircleDao
    abstract fun loanDao(): LoanDao
    abstract fun belongingDao(): BelongingDao

    companion object {
        private const val TAG = "WalletDatabase"
        const val DATABASE_NAME = "wallet_database"
        const val VERSION = 15

        /**
         * What was read stays in memory up to this size. SQLite's own 2 MB are less than some years of transactions, so
         * each look at them would decrypt every page again.
         */
        private const val CACHE_KILOBYTES = 8_000

        fun buildDatabase(
            context: Context,
            factory: androidx.sqlite.db.SupportSQLiteOpenHelper.Factory? = null,
            name: String = DATABASE_NAME
        ): WalletDatabase {
            val builder = Room.databaseBuilder(
                context.applicationContext,
                WalletDatabase::class.java,
                name
            )

            // Apply encryption factory if provided
            if (factory != null) {
                builder.openHelperFactory(factory)
            }

            return builder
                // Use TRUNCATE journal mode for better compatibility with SQLCipher
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        try {
                            Log.i(TAG, "Database onCreate: Creating new database")

                            // Insert default categories on database creation using SQL
                            // Do NOT set page_size here - it must be set before database creation
                            val timestamp = System.currentTimeMillis()
                            var categoryCount = 0

                            (DefaultCategories.getDefaultCategories() + SystemCategories.all()).forEach { category ->
                                db.execSQL("""
                                    INSERT OR IGNORE INTO categories
                                    (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                                    VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
                                """, arrayOf<Any>(
                                    category.id,
                                    category.name,
                                    category.icon,
                                    category.color,
                                    category.type.name,
                                    timestamp,
                                    timestamp
                                ))
                                categoryCount++
                            }

                            // No currency: the user chooses the first one, see SetUpUseCase
                            Log.i(TAG, "onCreate: Successfully inserted $categoryCount default categories")
                        } catch (e: Exception) {
                            Log.e(TAG, "onCreate FAILED: ${e.message}", e)
                            throw e
                        }
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        // It only runs when its first row is asked for, although there is none
                        db.query("PRAGMA cache_size = -$CACHE_KILOBYTES").use { it.moveToFirst() }
                    }
                })
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15)
                .build()
        }

        val MIGRATION_14_15: Migration = Migration14To15

        val MIGRATION_13_14: Migration = Migration13To14

        val MIGRATION_12_13: Migration = Migration12To13

        val MIGRATION_11_12: Migration = Migration11To12

        val MIGRATION_10_11: Migration = Migration10To11

        /** Adds debts with people, their payments, and the categories of their transactions. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `person_debts` (
                        `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `person` TEXT NOT NULL,
                        `direction` TEXT NOT NULL, `amount` TEXT NOT NULL, `currency` TEXT NOT NULL,
                        `description` TEXT NOT NULL, `date` INTEGER NOT NULL, `dueDate` INTEGER,
                        `transactionId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_person_debts_userId` ON `person_debts` (`userId`)")
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `debt_payments` (
                        `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `debtId` TEXT NOT NULL,
                        `amount` TEXT NOT NULL, `date` INTEGER NOT NULL, `transactionId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_payments_userId` ON `debt_payments` (`userId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_payments_debtId` ON `debt_payments` (`debtId`)")
                val timestamp = System.currentTimeMillis()
                SystemCategories.all().filter { it.id in SystemCategories.personDebtIds }.forEach { category ->
                    database.execSQL(
                        """
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
                        """,
                        arrayOf<Any>(category.id, category.name, category.icon, category.color, category.type.name, timestamp, timestamp)
                    )
                }
            }
        }

        /**
         * Adds budgets and recurring transactions, and indices for the transaction lists.
         * Existing rows are not touched.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_userId_timestamp` ON `transactions` (`userId`, `timestamp`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_fromWalletId` ON `transactions` (`fromWalletId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_toWalletId` ON `transactions` (`toWalletId`)")
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets` (
                        `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `categoryId` TEXT NOT NULL,
                        `amount` TEXT NOT NULL, `currency` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_userId` ON `budgets` (`userId`)")
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_transactions` (
                        `id` TEXT NOT NULL, `userId` TEXT NOT NULL, `amount` TEXT NOT NULL,
                        `type` TEXT NOT NULL, `description` TEXT NOT NULL, `categoryId` TEXT NOT NULL,
                        `fromWalletId` TEXT, `toWalletId` TEXT, `frequency` TEXT NOT NULL,
                        `startDate` INTEGER NOT NULL, `nextIndex` INTEGER NOT NULL, `isPaused` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_transactions_userId` ON `recurring_transactions` (`userId`)")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    Log.i(TAG, "Starting MIGRATION_1_2: Adding userId columns")

                    // Add userId column to wallets table with ORPHANED marker
                    database.execSQL("ALTER TABLE wallets ADD COLUMN userId TEXT NOT NULL DEFAULT 'ORPHANED_DATA'")
                    Log.d(TAG, "MIGRATION_1_2: Added userId to wallets table")

                    // Add userId column to transactions table with ORPHANED marker
                    database.execSQL("ALTER TABLE transactions ADD COLUMN userId TEXT NOT NULL DEFAULT 'ORPHANED_DATA'")
                    Log.d(TAG, "MIGRATION_1_2: Added userId to transactions table")

                    // Add userId column to categories table with ORPHANED marker (except defaults)
                    database.execSQL("ALTER TABLE categories ADD COLUMN userId TEXT NOT NULL DEFAULT 'ORPHANED_DATA'")
                    Log.d(TAG, "MIGRATION_1_2: Added userId to categories table")

                    // Update default categories to use 'default' userId
                    database.execSQL("UPDATE categories SET userId = 'default' WHERE isDefault = 1")
                    Log.d(TAG, "MIGRATION_1_2: Updated default categories userId")

                    Log.i(TAG, "MIGRATION_1_2 completed successfully")
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_1_2 FAILED: ${e.message}", e)
                    throw e
                }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    Log.i(TAG, "Starting MIGRATION_2_3: Adding default categories")
                    val timestamp = System.currentTimeMillis()

                    // Insert ALL default categories for existing users
                    // This ensures users migrating from v2 get all default categories, not just new ones

                    // Original default income categories
                    val originalIncomeCategories = listOf(
                    "('income_salary', 'default', 'Salary', '💼', '#4CAF50', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_freelance', 'default', 'Freelance', '💻', '#2196F3', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_investment', 'default', 'Investment', '📈', '#FF9800', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_gift', 'default', 'Gift', '🎁', '#E91E63', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_bonus', 'default', 'Bonus', '🎉', '#9C27B0', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_rental', 'default', 'Rental Income', '🏠', '#795548', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_refund', 'default', 'Refund', '↩️', '#607D8B', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_other', 'default', 'Other Income', '💰', '#00BCD4', 'INCOME', 1, 0, $timestamp, $timestamp, 0)"
                )

                // Original default expense categories
                val originalExpenseCategories = listOf(
                    "('expense_rent', 'default', 'Rent/Mortgage', '🏠', '#795548', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_food', 'default', 'Food & Dining', '🍽️', '#FF5722', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_groceries', 'default', 'Groceries', '🛒', '#4CAF50', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_transport', 'default', 'Transportation', '🚗', '#2196F3', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_utilities', 'default', 'Utilities', '⚡', '#FFC107', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_entertainment', 'default', 'Entertainment', '🎬', '#9C27B0', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_shopping', 'default', 'Shopping', '🛍️', '#E91E63', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_health', 'default', 'Health & Medical', '🏥', '#F44336', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_education', 'default', 'Education', '📚', '#3F51B5', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_travel', 'default', 'Travel', '✈️', '#00BCD4', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_bills', 'default', 'Bills', '🧾', '#607D8B', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_fitness', 'default', 'Fitness & Sports', '🏋️', '#FF6F00', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_pets', 'default', 'Pets', '🐾', '#8D6E63', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_home', 'default', 'Home & Garden', '🏡', '#689F38', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_subscriptions', 'default', 'Subscriptions', '📱', '#5E35B1', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_insurance', 'default', 'Insurance', '🛡️', '#1565C0', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_personal_care', 'default', 'Personal Care', '💇', '#EC407A', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_clothing', 'default', 'Clothing', '👔', '#AB47BC', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_fuel', 'default', 'Gas & Fuel', '⛽', '#EF6C00', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_internet', 'default', 'Internet & Phone', '📡', '#0097A7', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_coffee', 'default', 'Coffee & Snacks', '☕', '#6D4C41', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_gifts', 'default', 'Gifts Given', '🎁', '#D81B60', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_charity', 'default', 'Charity & Donations', '❤️', '#C62828', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_car_maintenance', 'default', 'Car Maintenance', '🔧', '#455A64', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_restaurants', 'default', 'Restaurants & Bars', '🍷', '#6A1B9A', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_loans', 'default', 'Loans & Debt', '🏦', '#424242', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_savings', 'default', 'Savings', '🐷', '#F48FB1', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_children', 'default', 'Children & Childcare', '👶', '#FFB74D', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_business', 'default', 'Business Expenses', '💼', '#5D4037', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_parking', 'default', 'Parking & Tolls', '🅿️', '#78909C', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_laundry', 'default', 'Laundry & Cleaning', '🧺', '#64B5F6', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_books', 'default', 'Books & Media', '📖', '#9575CD', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_furniture', 'default', 'Furniture & Appliances', '🛋️', '#A1887F', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_taxes', 'default', 'Taxes', '📋', '#757575', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_other', 'default', 'Other Expense', '💸', '#9E9E9E', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)"
                )

                // Insert all income categories
                var incomeCount = 0
                originalIncomeCategories.forEach { values ->
                    database.execSQL("""
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES $values
                    """)
                    incomeCount++
                }
                Log.d(TAG, "MIGRATION_2_3: Inserted $incomeCount income categories")

                // Insert all expense categories
                var expenseCount = 0
                originalExpenseCategories.forEach { values ->
                    database.execSQL("""
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES $values
                    """)
                    expenseCount++
                }
                Log.d(TAG, "MIGRATION_2_3: Inserted $expenseCount expense categories")

                    Log.i(TAG, "MIGRATION_2_3 completed successfully - Total categories: ${incomeCount + expenseCount}")
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_2_3 FAILED: ${e.message}", e)
                    throw e
                }
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    Log.i(TAG, "Starting MIGRATION_3_4: Ensuring all default categories exist")

                    // For users upgrading from v3, ensure ALL default categories exist
                    // This fixes the issue where users who upgraded to v3 before the fix
                    // didn't receive all default categories
                    val timestamp = System.currentTimeMillis()

                    // All default income categories
                    val allIncomeCategories = listOf(
                    "('income_salary', 'default', 'Salary', '💼', '#4CAF50', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_freelance', 'default', 'Freelance', '💻', '#2196F3', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_investment', 'default', 'Investment', '📈', '#FF9800', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_gift', 'default', 'Gift', '🎁', '#E91E63', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_bonus', 'default', 'Bonus', '🎉', '#9C27B0', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_rental', 'default', 'Rental Income', '🏠', '#795548', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_refund', 'default', 'Refund', '↩️', '#607D8B', 'INCOME', 1, 0, $timestamp, $timestamp, 0)",
                    "('income_other', 'default', 'Other Income', '💰', '#00BCD4', 'INCOME', 1, 0, $timestamp, $timestamp, 0)"
                )

                // All default expense categories
                val allExpenseCategories = listOf(
                    "('expense_rent', 'default', 'Rent/Mortgage', '🏠', '#795548', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_food', 'default', 'Food & Dining', '🍽️', '#FF5722', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_groceries', 'default', 'Groceries', '🛒', '#4CAF50', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_transport', 'default', 'Transportation', '🚗', '#2196F3', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_utilities', 'default', 'Utilities', '⚡', '#FFC107', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_entertainment', 'default', 'Entertainment', '🎬', '#9C27B0', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_shopping', 'default', 'Shopping', '🛍️', '#E91E63', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_health', 'default', 'Health & Medical', '🏥', '#F44336', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_education', 'default', 'Education', '📚', '#3F51B5', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_travel', 'default', 'Travel', '✈️', '#00BCD4', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_bills', 'default', 'Bills', '🧾', '#607D8B', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_fitness', 'default', 'Fitness & Sports', '🏋️', '#FF6F00', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_pets', 'default', 'Pets', '🐾', '#8D6E63', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_home', 'default', 'Home & Garden', '🏡', '#689F38', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_subscriptions', 'default', 'Subscriptions', '📱', '#5E35B1', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_insurance', 'default', 'Insurance', '🛡️', '#1565C0', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_personal_care', 'default', 'Personal Care', '💇', '#EC407A', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_clothing', 'default', 'Clothing', '👔', '#AB47BC', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_fuel', 'default', 'Gas & Fuel', '⛽', '#EF6C00', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_internet', 'default', 'Internet & Phone', '📡', '#0097A7', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_coffee', 'default', 'Coffee & Snacks', '☕', '#6D4C41', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_gifts', 'default', 'Gifts Given', '🎁', '#D81B60', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_charity', 'default', 'Charity & Donations', '❤️', '#C62828', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_car_maintenance', 'default', 'Car Maintenance', '🔧', '#455A64', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_restaurants', 'default', 'Restaurants & Bars', '🍷', '#6A1B9A', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_loans', 'default', 'Loans & Debt', '🏦', '#424242', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_savings', 'default', 'Savings', '🐷', '#F48FB1', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_children', 'default', 'Children & Childcare', '👶', '#FFB74D', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_business', 'default', 'Business Expenses', '💼', '#5D4037', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_parking', 'default', 'Parking & Tolls', '🅿️', '#78909C', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_laundry', 'default', 'Laundry & Cleaning', '🧺', '#64B5F6', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_books', 'default', 'Books & Media', '📖', '#9575CD', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_furniture', 'default', 'Furniture & Appliances', '🛋️', '#A1887F', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_taxes', 'default', 'Taxes', '📋', '#757575', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)",
                    "('expense_other', 'default', 'Other Expense', '💸', '#9E9E9E', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)"
                )

                // Insert all income categories (INSERT OR IGNORE prevents duplicates)
                var incomeCount = 0
                allIncomeCategories.forEach { values ->
                    database.execSQL("""
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES $values
                    """)
                    incomeCount++
                }
                Log.d(TAG, "MIGRATION_3_4: Processed $incomeCount income categories")

                // Insert all expense categories (INSERT OR IGNORE prevents duplicates)
                var expenseCount = 0
                allExpenseCategories.forEach { values ->
                    database.execSQL("""
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES $values
                    """)
                    expenseCount++
                }
                Log.d(TAG, "MIGRATION_3_4: Processed $expenseCount expense categories")

                    // Count actual categories in database
                    val cursor = database.query("SELECT COUNT(*) FROM categories WHERE userId = 'default' AND isDeleted = 0")
                    cursor.moveToFirst()
                    val totalCount = cursor.getInt(0)
                    cursor.close()

                    Log.i(TAG, "MIGRATION_3_4 completed successfully - Total default categories in DB: $totalCount")
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_3_4 FAILED: ${e.message}", e)
                    throw e
                }
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    Log.i(TAG, "Starting MIGRATION_4_5: Fixing default categories")

                    val timestamp = System.currentTimeMillis()

                    // Define all default categories using DefaultCategories data
                    val defaultCategories = DefaultCategories.getDefaultCategories()

                    // Insert all default categories (INSERT OR REPLACE ensures they exist)
                    var insertedCount = 0
                    defaultCategories.forEach { category ->
                        database.execSQL("""
                            INSERT OR REPLACE INTO categories
                            (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                            VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
                        """, arrayOf<Any>(
                            category.id,
                            category.name,
                            category.icon,
                            category.color,
                            category.type.name,
                            timestamp,
                            timestamp
                        ))
                        insertedCount++
                    }

                    Log.d(TAG, "MIGRATION_4_5: Inserted/updated $insertedCount default categories")

                    // Count actual categories in database
                    val cursor = database.query("SELECT COUNT(*) FROM categories WHERE userId = 'default' AND isDeleted = 0")
                    cursor.moveToFirst()
                    val totalCount = cursor.getInt(0)
                    cursor.close()

                    Log.i(TAG, "MIGRATION_4_5 completed successfully - Total default categories in DB: $totalCount")
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_4_5 FAILED: ${e.message}", e)
                    throw e
                }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    Log.i(TAG, "Starting MIGRATION_5_6: Adding multi-currency support")
                    val timestamp = System.currentTimeMillis()

                    // 1. Create currencies table
                    database.execSQL("""
                        CREATE TABLE IF NOT EXISTS currencies (
                            code TEXT PRIMARY KEY NOT NULL,
                            name TEXT NOT NULL,
                            symbol TEXT NOT NULL,
                            exchange_rate_to_default TEXT NOT NULL,
                            is_default INTEGER NOT NULL DEFAULT 0,
                            is_system_currency INTEGER NOT NULL DEFAULT 0,
                            is_manual_rate INTEGER NOT NULL DEFAULT 0,
                            created_at INTEGER NOT NULL,
                            updated_at INTEGER NOT NULL,
                            last_rate_update INTEGER
                        )
                    """)
                    Log.d(TAG, "MIGRATION_5_6: Created currencies table")

                    // 2. Insert USD as system currency (cannot be deleted) and EUR as regular currency
                    database.execSQL("""
                        INSERT OR IGNORE INTO currencies
                        (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, created_at, updated_at, last_rate_update)
                        VALUES ('USD', 'US Dollar', '$', '1.0', 1, 1, 0, $timestamp, $timestamp, $timestamp)
                    """)
                    database.execSQL("""
                        INSERT OR IGNORE INTO currencies
                        (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, created_at, updated_at, last_rate_update)
                        VALUES ('EUR', 'Euro', '€', '0.92', 0, 0, 0, $timestamp, $timestamp, $timestamp)
                    """)
                    Log.d(TAG, "MIGRATION_5_6: Inserted USD (system) and EUR (regular)")

                    // 3. Add currency columns to transactions table with default values
                    database.execSQL("ALTER TABLE transactions ADD COLUMN original_currency TEXT NOT NULL DEFAULT 'USD'")
                    database.execSQL("ALTER TABLE transactions ADD COLUMN default_currency TEXT NOT NULL DEFAULT 'USD'")
                    database.execSQL("ALTER TABLE transactions ADD COLUMN amount_in_default_currency TEXT NOT NULL DEFAULT '0.0'")
                    database.execSQL("ALTER TABLE transactions ADD COLUMN exchange_rate TEXT NOT NULL DEFAULT '1.0'")
                    Log.d(TAG, "MIGRATION_5_6: Added currency columns to transactions table")

                    // 4. Populate transaction currency fields based on wallet currency
                    // For existing transactions, we need to:
                    // - Set original_currency from the wallet's currency
                    // - Set default_currency to 'USD' (the default)
                    // - Copy amount to amount_in_default_currency (assuming all were in USD)
                    // - Set exchange_rate to 1.0 (assuming all were in USD)
                    database.execSQL("""
                        UPDATE transactions
                        SET original_currency = COALESCE(
                            (SELECT currency FROM wallets WHERE wallets.id = transactions.fromWalletId),
                            'USD'
                        ),
                        default_currency = 'USD',
                        amount_in_default_currency = amount,
                        exchange_rate = '1.0'
                        WHERE fromWalletId IS NOT NULL
                    """)
                    Log.d(TAG, "MIGRATION_5_6: Updated existing transactions with currency data")

                    // Count migrations
                    val cursor = database.query("SELECT COUNT(*) FROM currencies")
                    cursor.moveToFirst()
                    val totalCurrencies = cursor.getInt(0)
                    cursor.close()

                    Log.i(TAG, "MIGRATION_5_6 completed successfully - Total currencies: $totalCurrencies")
                } catch (e: Exception) {
                    Log.e(TAG, "MIGRATION_5_6 FAILED: ${e.message}", e)
                    throw e
                }
            }
        }
    
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                Log.i(TAG, "Starting MIGRATION_6_7: Adding destination_amount to transactions")
                KnownTable.VERSION_6.forEach { it.restore(database) }
                database.execSQL("ALTER TABLE transactions ADD COLUMN destination_amount TEXT")

                // Same-currency transfers credited exactly the transferred amount
                database.execSQL("UPDATE transactions SET destination_amount = amount WHERE type = 'TRANSFER'")

                // Cross-currency transfers credited amount / fromRate * toRate (see AddTransactionUseCase)
                database.execSQL("""
                    UPDATE transactions
                    SET destination_amount = printf('%.2f',
                        CAST(amount AS REAL)
                        / CAST((SELECT c.exchange_rate_to_default FROM wallets w JOIN currencies c ON c.code = w.currency WHERE w.id = transactions.fromWalletId) AS REAL)
                        * CAST((SELECT c.exchange_rate_to_default FROM wallets w JOIN currencies c ON c.code = w.currency WHERE w.id = transactions.toWalletId) AS REAL))
                    WHERE type = 'TRANSFER'
                    AND (SELECT currency FROM wallets WHERE id = transactions.fromWalletId)
                        <> (SELECT currency FROM wallets WHERE id = transactions.toWalletId)
                    AND (SELECT c.exchange_rate_to_default FROM wallets w JOIN currencies c ON c.code = w.currency WHERE w.id = transactions.fromWalletId) IS NOT NULL
                    AND (SELECT c.exchange_rate_to_default FROM wallets w JOIN currencies c ON c.code = w.currency WHERE w.id = transactions.toWalletId) IS NOT NULL
                """)
                Log.i(TAG, "MIGRATION_6_7 completed successfully")
            }
        }

        /**
         * Data only, no schema change:
         * 1. Seeds the app's own categories (transfer, settlement, balance adjustment) as
         *    shared rows so lists can always name them.
         * 2. Fills the currency record on existing rows. MIGRATION_5_6 assumed every row was
         *    in USD and skipped income. Rows now get their wallet's currency, the current
         *    default currency, the current rate, and the amount converted at that rate.
         *    Historical rates are unknown, so for rows written before this version the
         *    converted amount is an estimate.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                Log.i(TAG, "Starting MIGRATION_7_8")
                val timestamp = System.currentTimeMillis()
                SystemCategories.all().forEach { category ->
                    database.execSQL(
                        """
                        INSERT OR IGNORE INTO categories
                        (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                        VALUES (?, 'default', ?, ?, ?, ?, 1, 0, ?, ?, 0)
                        """,
                        arrayOf<Any>(category.id, category.name, category.icon, category.color, category.type.name, timestamp, timestamp)
                    )
                }

                database.execSQL(
                    """
                    UPDATE transactions SET original_currency = COALESCE(
                        (SELECT currency FROM wallets WHERE wallets.id =
                            CASE WHEN transactions.type = 'INCOME' THEN transactions.toWalletId ELSE transactions.fromWalletId END),
                        original_currency)
                    """
                )
                database.execSQL(
                    """
                    UPDATE transactions SET
                        default_currency = COALESCE((SELECT code FROM currencies WHERE is_default = 1 LIMIT 1), default_currency),
                        exchange_rate = COALESCE((SELECT exchange_rate_to_default FROM currencies WHERE code = transactions.original_currency), '1'),
                        amount_in_default_currency = COALESCE(
                            (SELECT printf('%.2f', CAST(transactions.amount AS REAL) / CAST(exchange_rate_to_default AS REAL))
                             FROM currencies WHERE code = transactions.original_currency AND CAST(exchange_rate_to_default AS REAL) > 0),
                            transactions.amount)
                    """
                )
                Log.i(TAG, "MIGRATION_7_8 completed successfully")
            }
        }
    }
}

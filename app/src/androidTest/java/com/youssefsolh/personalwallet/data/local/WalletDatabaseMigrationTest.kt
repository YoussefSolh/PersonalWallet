package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * Comprehensive migration tests for WalletDatabase
 * Tests category insertion and data integrity across migrations
 */
@RunWith(AndroidJUnit4::class)
class WalletDatabaseMigrationTest {

    private val TEST_DB = "migration-test"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        WalletDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    @Throws(IOException::class)
    fun tearDown() {
        // Clean up the test database
        context.deleteDatabase(TEST_DB)
    }

    @Test
    @Throws(IOException::class)
    fun testMigration4To5_insertsDefaultCategories() {
        // Create database at version 4
        helper.createDatabase(TEST_DB, 4).apply {
            // Create the categories table (simulating existing v4 database)
            execSQL("""
                CREATE TABLE IF NOT EXISTS categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    userId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    icon TEXT NOT NULL,
                    color TEXT NOT NULL,
                    type TEXT NOT NULL,
                    isDefault INTEGER NOT NULL DEFAULT 0,
                    isCustom INTEGER NOT NULL DEFAULT 0,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL DEFAULT 0
                )
            """)
            close()
        }

        // Run the migration to version 5
        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true,
            WalletDatabase.MIGRATION_4_5)

        // Query categories from the database
        val cursor = db.query("SELECT * FROM categories WHERE userId = 'default' AND isDeleted = 0")

        val categoriesCount = cursor.count
        val expectedCount = DefaultCategories.getDefaultCategories().size

        // Verify all default categories were inserted
        assertEquals("Should have $expectedCount default categories", expectedCount, categoriesCount)

        // Verify category structure and data
        val categoryIds = mutableListOf<String>()
        while (cursor.moveToNext()) {
            val idIndex = cursor.getColumnIndex("id")
            val userIdIndex = cursor.getColumnIndex("userId")
            val nameIndex = cursor.getColumnIndex("name")
            val iconIndex = cursor.getColumnIndex("icon")
            val colorIndex = cursor.getColumnIndex("color")
            val typeIndex = cursor.getColumnIndex("type")
            val isDefaultIndex = cursor.getColumnIndex("isDefault")
            val isDeletedIndex = cursor.getColumnIndex("isDeleted")

            val id = cursor.getString(idIndex)
            val userId = cursor.getString(userIdIndex)
            val name = cursor.getString(nameIndex)
            val icon = cursor.getString(iconIndex)
            val color = cursor.getString(colorIndex)
            val type = cursor.getString(typeIndex)
            val isDefault = cursor.getInt(isDefaultIndex)
            val isDeleted = cursor.getInt(isDeletedIndex)

            // Verify each category has correct structure
            assertNotNull("Category ID should not be null", id)
            assertEquals("Default categories should have userId = 'default'", "default", userId)
            assertNotNull("Category name should not be null", name)
            assertNotNull("Category icon should not be null", icon)
            assertNotNull("Category color should not be null", color)
            assertTrue("Category type should be INCOME or EXPENSE",
                type == "INCOME" || type == "EXPENSE")
            assertEquals("Should be marked as default", 1, isDefault)
            assertEquals("Should not be deleted", 0, isDeleted)

            categoryIds.add(id)
        }
        cursor.close()

        // Verify specific categories exist
        assertTrue("Should have income_salary category", categoryIds.contains("income_salary"))
        assertTrue("Should have expense_rent category", categoryIds.contains("expense_rent"))
        assertTrue("Should have expense_food category", categoryIds.contains("expense_food"))

        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration4To5_doesNotDuplicateExistingCategories() {
        // Create database at version 4 with some existing categories
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL("""
                CREATE TABLE IF NOT EXISTS categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    userId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    icon TEXT NOT NULL,
                    color TEXT NOT NULL,
                    type TEXT NOT NULL,
                    isDefault INTEGER NOT NULL DEFAULT 0,
                    isCustom INTEGER NOT NULL DEFAULT 0,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL DEFAULT 0
                )
            """)

            // Insert a few existing categories
            val timestamp = System.currentTimeMillis()
            execSQL("""
                INSERT INTO categories
                (id, userId, name, icon, color, type, isDefault, isCustom, createdAt, updatedAt, isDeleted)
                VALUES
                ('income_salary', 'default', 'Salary', '💼', '#4CAF50', 'INCOME', 1, 0, $timestamp, $timestamp, 0),
                ('expense_rent', 'default', 'Rent/Mortgage', '🏠', '#795548', 'EXPENSE', 1, 0, $timestamp, $timestamp, 0)
            """)
            close()
        }

        // Run the migration to version 5
        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true,
            WalletDatabase.MIGRATION_4_5)

        // Query categories
        val cursor = db.query("SELECT COUNT(*) FROM categories WHERE userId = 'default' AND isDeleted = 0")
        cursor.moveToFirst()
        val count = cursor.getInt(0)
        cursor.close()

        val expectedCount = DefaultCategories.getDefaultCategories().size

        // Should have all categories, no duplicates due to INSERT OR REPLACE
        assertEquals("Should have all default categories without duplicates", expectedCount, count)

        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration4To5_categoriesAreNotDeleted() {
        // Create database at version 4
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL("""
                CREATE TABLE IF NOT EXISTS categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    userId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    icon TEXT NOT NULL,
                    color TEXT NOT NULL,
                    type TEXT NOT NULL,
                    isDefault INTEGER NOT NULL DEFAULT 0,
                    isCustom INTEGER NOT NULL DEFAULT 0,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL DEFAULT 0
                )
            """)
            close()
        }

        // Run the migration
        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true,
            WalletDatabase.MIGRATION_4_5)

        // Query for deleted categories
        val cursor = db.query("SELECT COUNT(*) FROM categories WHERE userId = 'default' AND isDeleted = 1")
        cursor.moveToFirst()
        val deletedCount = cursor.getInt(0)
        cursor.close()

        assertEquals("No categories should be marked as deleted", 0, deletedCount)

        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration4To5_bothIncomeAndExpenseCategoriesExist() {
        // Create database at version 4
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL("""
                CREATE TABLE IF NOT EXISTS categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    userId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    icon TEXT NOT NULL,
                    color TEXT NOT NULL,
                    type TEXT NOT NULL,
                    isDefault INTEGER NOT NULL DEFAULT 0,
                    isCustom INTEGER NOT NULL DEFAULT 0,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL DEFAULT 0
                )
            """)
            close()
        }

        // Run the migration
        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true,
            WalletDatabase.MIGRATION_4_5)

        // Query income categories
        val incomeCursor = db.query(
            "SELECT COUNT(*) FROM categories WHERE userId = 'default' AND type = 'INCOME' AND isDeleted = 0"
        )
        incomeCursor.moveToFirst()
        val incomeCount = incomeCursor.getInt(0)
        incomeCursor.close()

        // Query expense categories
        val expenseCursor = db.query(
            "SELECT COUNT(*) FROM categories WHERE userId = 'default' AND type = 'EXPENSE' AND isDeleted = 0"
        )
        expenseCursor.moveToFirst()
        val expenseCount = expenseCursor.getInt(0)
        expenseCursor.close()

        // Count from DefaultCategories
        val defaultCategories = DefaultCategories.getDefaultCategories()
        val expectedIncomeCount = defaultCategories.count { it.type.name == "INCOME" }
        val expectedExpenseCount = defaultCategories.count { it.type.name == "EXPENSE" }

        assertEquals("Should have $expectedIncomeCount income categories", expectedIncomeCount, incomeCount)
        assertEquals("Should have $expectedExpenseCount expense categories", expectedExpenseCount, expenseCount)
        assertTrue("Should have both income and expense categories", incomeCount > 0 && expenseCount > 0)

        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testNewDatabaseCreation_hasDefaultCategories() {
        // Create a new database using buildDatabase method, under its own name so it
        // never touches the app's encrypted database
        context.deleteDatabase(CREATION_DB)
        val database = WalletDatabase.buildDatabase(context, name = CREATION_DB)

        val cursor = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM categories WHERE userId = 'default' AND isDeleted = 0"
        )
        cursor.moveToFirst()
        val count = cursor.getInt(0)
        cursor.close()

        val expectedCount = DefaultCategories.getDefaultCategories().size + SystemCategories.all().size
        assertEquals("New database should have all default and system categories", expectedCount, count)

        database.close()
        context.deleteDatabase(CREATION_DB)
    }

    // ========== 5 -> 6 -> 7 -> 8 ==========

    private fun insertWallet(db: androidx.sqlite.db.SupportSQLiteDatabase, id: String, currency: String, balance: String = "100.00") {
        db.execSQL(
            "INSERT INTO wallets (id, userId, name, balance, currency, createdAt, updatedAt, isDeleted) VALUES (?, 'u', ?, ?, ?, 1, 1, 0)",
            arrayOf(id, id, balance, currency)
        )
    }

    private fun queryString(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String, vararg args: Any?): String? {
        db.query(sql, args).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    /**
     * Version 5 as it was before MIGRATION_5_6: no currencies table and no currency
     * columns on transactions. Running every migration from here and validating against
     * the current schema checks MIGRATION_5_6's DDL against the entities.
     */
    @Test
    @Throws(IOException::class)
    fun testMigration5To10_chainMatchesCurrentSchema() {
        helper.createDatabase(TEST_DB, 5).apply {
            insertWallet(this, "w1", "USD")
            insertWallet(this, "w2", "USD")
            execSQL(
                "INSERT INTO transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted) " +
                    "VALUES ('t1', 'u', '10.00', 'INCOME', 'pay', 'income_salary', NULL, 'w1', 0, 0, NULL, 1, 1, 1, 0)"
            )
            execSQL(
                "INSERT INTO transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted) " +
                    "VALUES ('t2', 'u', '4.00', 'TRANSFER', 'move', 'transfer', 'w1', 'w2', 0, 0, NULL, 1, 1, 1, 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 11, true,
            WalletDatabase.MIGRATION_5_6, WalletDatabase.MIGRATION_6_7, WalletDatabase.MIGRATION_7_8,
            WalletDatabase.MIGRATION_8_9, WalletDatabase.MIGRATION_9_10, WalletDatabase.MIGRATION_10_11
        )

        assertEquals("4.00", queryString(db, "SELECT destination_amount FROM transactions WHERE id = 't2'"))
        assertEquals("USD", queryString(db, "SELECT original_currency FROM transactions WHERE id = 't1'"))
        assertEquals("10.00", queryString(db, "SELECT amount_in_default_currency FROM transactions WHERE id = 't1'"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration6To7_setsDestinationAmount() {
        helper.createDatabase(TEST_DB, 6).apply {
            execSQL(
                "INSERT INTO currencies (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, created_at, updated_at, last_rate_update) " +
                    "VALUES ('USD', 'US Dollar', '$', '1', 1, 1, 0, 1, 1, NULL), ('EUR', 'Euro', '€', '0.5', 0, 0, 1, 1, 1, NULL)"
            )
            insertWallet(this, "usd1", "USD")
            insertWallet(this, "usd2", "USD")
            insertWallet(this, "eur", "EUR")
            insertWallet(this, "gbp", "GBP") // no currency row
            val cols = "(id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, amount_in_default_currency, exchange_rate)"
            execSQL("INSERT INTO transactions $cols VALUES ('same', 'u', '10.00', 'TRANSFER', 'x', 'transfer', 'usd1', 'usd2', 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '10.00', '1')")
            execSQL("INSERT INTO transactions $cols VALUES ('cross', 'u', '10.00', 'TRANSFER', 'x', 'transfer', 'usd1', 'eur', 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '10.00', '1')")
            execSQL("INSERT INTO transactions $cols VALUES ('norate', 'u', '7.00', 'TRANSFER', 'x', 'transfer', 'usd1', 'gbp', 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '7.00', '1')")
            execSQL("INSERT INTO transactions $cols VALUES ('exp', 'u', '3.00', 'EXPENSE', 'x', 'expense_food', 'usd1', NULL, 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '3.00', '1')")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 7, true, WalletDatabase.MIGRATION_6_7)

        assertEquals("10.00", queryString(db, "SELECT destination_amount FROM transactions WHERE id = 'same'"))
        assertEquals("5.00", queryString(db, "SELECT destination_amount FROM transactions WHERE id = 'cross'"))
        // No rate for GBP: falls back to the transferred amount
        assertEquals("7.00", queryString(db, "SELECT destination_amount FROM transactions WHERE id = 'norate'"))
        assertNull(queryString(db, "SELECT destination_amount FROM transactions WHERE id = 'exp'"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration7To8_seedsSystemCategoriesAndFillsCurrencyRecord() {
        helper.createDatabase(TEST_DB, 7).apply {
            execSQL(
                "INSERT INTO currencies (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, created_at, updated_at, last_rate_update) " +
                    "VALUES ('USD', 'US Dollar', '$', '1', 1, 1, 0, 1, 1, NULL), ('EUR', 'Euro', '€', '0.8', 0, 0, 1, 1, 1, NULL)"
            )
            insertWallet(this, "eur", "EUR")
            val cols = "(id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, amount_in_default_currency, exchange_rate, destination_amount)"
            // Income was skipped by MIGRATION_5_6 and left as USD / 0.0
            execSQL("INSERT INTO transactions $cols VALUES ('inc', 'u', '8.00', 'INCOME', 'x', 'income_salary', NULL, 'eur', 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '0.0', '1.0', NULL)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 8, true, WalletDatabase.MIGRATION_7_8)

        assertEquals("EUR", queryString(db, "SELECT original_currency FROM transactions WHERE id = 'inc'"))
        assertEquals("10.00", queryString(db, "SELECT amount_in_default_currency FROM transactions WHERE id = 'inc'"))
        assertEquals("0.8", queryString(db, "SELECT exchange_rate FROM transactions WHERE id = 'inc'"))
        SystemCategories.all().forEach { category ->
            assertEquals(
                "default",
                queryString(db, "SELECT userId FROM categories WHERE id = ?", category.id)
            )
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration8To9_keepsTransactionsAndAddsTheNewTables() {
        helper.createDatabase(TEST_DB, 8).apply {
            insertWallet(this, "w1", "USD")
            val cols = "(id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, amount_in_default_currency, exchange_rate, destination_amount)"
            execSQL("INSERT INTO transactions $cols VALUES ('t1', 'u', '8.00', 'EXPENSE', 'tea', 'expense_food', 'w1', NULL, 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '8.00', '1', NULL)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, WalletDatabase.MIGRATION_8_9)

        assertEquals("8.00", queryString(db, "SELECT amount FROM transactions WHERE id = 't1'"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM budgets"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM recurring_transactions"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration9To10_addsDebtsWithPeopleAndTheirCategories() {
        helper.createDatabase(TEST_DB, 9).apply {
            insertWallet(this, "w1", "USD")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 10, true, WalletDatabase.MIGRATION_9_10)

        assertEquals("1", queryString(db, "SELECT COUNT(*) FROM wallets"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM person_debts"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM debt_payments"))
        SystemCategories.personDebtIds.forEach { id ->
            assertEquals("default", queryString(db, "SELECT userId FROM categories WHERE id = ?", id))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration10To11_storesStartingBalancesAndDecimals() {
        helper.createDatabase(TEST_DB, 10).apply {
            execSQL(
                "INSERT INTO currencies (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, created_at, updated_at, last_rate_update) " +
                    "VALUES ('USD', 'US Dollar', '$', '1', 1, 1, 0, 1, 1, NULL), ('KWD', 'Dinar', 'KD', '0.3', 0, 0, 1, 1, 1, NULL), " +
                    "('JPY', 'Yen', '¥', '150', 0, 0, 1, 1, 1, NULL), ('MINE', 'Points', 'P', '10', 0, 0, 1, 1, 1, NULL)"
            )
            insertWallet(this, "cash", "USD")
            insertWallet(this, "dinar", "KWD")
            execSQL("UPDATE wallets SET balance = '100.10' WHERE id = 'cash'")
            execSQL("UPDATE wallets SET balance = '3.255' WHERE id = 'dinar'")
            val cols = "(id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, amount_in_default_currency, exchange_rate, destination_amount)"
            fun row(id: String, amount: String, type: String, from: String?, to: String?, deleted: Int = 0, credited: String? = null) = execSQL(
                "INSERT INTO transactions $cols VALUES (?, 'u', ?, ?, '', 'c', ?, ?, 0, 0, NULL, 1, 1, 1, ?, 'USD', 'USD', ?, '1', ?)",
                arrayOf<Any?>(id, amount, type, from, to, deleted, amount, credited)
            )
            row("in", "0.10", "INCOME", null, "cash")
            row("out", "20.00", "EXPENSE", "cash", null)
            row("gone", "7.00", "EXPENSE", "cash", null, deleted = 1)
            row("move", "10.00", "TRANSFER", "cash", "dinar", credited = "3.005")
            row("to nowhere", "5.00", "TRANSFER", "cash", "a wallet that is gone")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 11, true, WalletDatabase.MIGRATION_10_11)

        // 100.10 now, after +0.10, -20.00, -10.00 and -5.00
        assertEquals("135.00", queryString(db, "SELECT openingBalance FROM wallets WHERE id = 'cash'"))
        assertEquals("0.250", queryString(db, "SELECT openingBalance FROM wallets WHERE id = 'dinar'"))
        assertEquals("NORMAL", queryString(db, "SELECT kind FROM wallets WHERE id = 'cash'"))
        assertEquals("1", queryString(db, "SELECT isInTotal FROM wallets WHERE id = 'cash'"))
        assertEquals("3", queryString(db, "SELECT decimals FROM currencies WHERE code = 'KWD'"))
        assertEquals("0", queryString(db, "SELECT decimals FROM currencies WHERE code = 'JPY'"))
        assertEquals("2", queryString(db, "SELECT decimals FROM currencies WHERE code = 'MINE'"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM attachments"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration11To12_changesNothingThatIsThere() {
        helper.createDatabase(TEST_DB, 11).apply {
            execSQL(
                "INSERT INTO transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, isDebt, debtSettled, " +
                    "relatedTransactionId, timestamp, createdAt, updatedAt, isDeleted, original_currency, default_currency, " +
                    "amount_in_default_currency, exchange_rate, destination_amount, importId, isChecked) " +
                    "VALUES ('t', 'u', '12.50', 'EXPENSE', 'Tea', 'c', 'w', NULL, 0, 0, NULL, 1, 1, 1, 0, 'USD', 'USD', '12.50', '1', NULL, NULL, 1)"
            )
            execSQL(
                "INSERT INTO currencies (code, name, symbol, exchange_rate_to_default, is_default, is_system_currency, is_manual_rate, " +
                    "created_at, updated_at, last_rate_update, decimals) VALUES ('EUR', 'Euro', '€', '0.92', 0, 0, 0, 1, 1, NULL, 2)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, WalletDatabase.MIGRATION_11_12)
        assertEquals("12.50", queryString(db, "SELECT amount FROM transactions WHERE id = 't' AND parts IS NULL AND tags IS NULL"))
        assertEquals("0.92", queryString(db, "SELECT exchange_rate_to_default FROM currencies WHERE second_rate IS NULL AND uses_second_rate = 0"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration12To13_changesNothingThatIsThere() {
        helper.createDatabase(TEST_DB, 12).apply {
            execSQL(
                "INSERT INTO wallets (id, userId, name, balance, currency, createdAt, updatedAt, isDeleted, openingBalance, kind, goalAmount, " +
                    "goalDate, isInTotal, creditLimit, statementDay, dueDay) " +
                    "VALUES ('w', 'u', 'Card', '-12.50', 'USD', 1, 1, 0, '0', 'CARD', NULL, NULL, 1, '500', 5, 20)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, WalletDatabase.MIGRATION_12_13)
        assertEquals("-12.50", queryString(db, "SELECT balance FROM wallets WHERE accountType IS NULL AND isEveryday = 1 AND openingOnBill IS NULL"))
        assertEquals("0", queryString(db, "SELECT COUNT(*) FROM debit_cards"))
        assertEquals("default", queryString(db, "SELECT userId FROM categories WHERE id = 'income_interest'"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration13To14_changesNothingThatIsThere() {
        helper.createDatabase(TEST_DB, 13).apply {
            execSQL(
                "INSERT INTO recurring_transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, frequency, startDate, " +
                    "nextIndex, isPaused, createdAt, updatedAt, endDate, asksFirst, instalmentTotal) " +
                    "VALUES ('r', 'u', '12.50', 'EXPENSE', 'Phone', 'c', 'w', NULL, 'MONTHLY', 5, 3, 0, 1, 1, NULL, 1, NULL)"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, WalletDatabase.MIGRATION_13_14)
        assertEquals("12.50", queryString(db, "SELECT amount FROM recurring_transactions WHERE nextIndex = 3 AND asksFirst = 1 AND debitCardId IS NULL"))
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigration14To15_changesNothingThatIsThere() {
        helper.createDatabase(TEST_DB, 14).apply {
            execSQL(
                "INSERT INTO person_debts (id, userId, person, direction, amount, currency, description, date, dueDate, transactionId, createdAt, updatedAt) " +
                    "VALUES ('d', 'u', 'Sam', 'LENT', '40.00', 'USD', '', 5, NULL, 't', 1, 1)"
            )
            execSQL("INSERT INTO debt_payments (id, userId, debtId, amount, date, transactionId, createdAt) VALUES ('p', 'u', 'd', '7.50', 6, NULL, 2)")
            execSQL(
                "INSERT INTO recurring_transactions (id, userId, amount, type, description, categoryId, fromWalletId, toWalletId, frequency, startDate, " +
                    "nextIndex, isPaused, createdAt, updatedAt, endDate, asksFirst, instalmentTotal, debitCardId) " +
                    "VALUES ('r', 'u', '12.50', 'EXPENSE', 'Phone', 'c', 'w', NULL, 'MONTHLY', 5, 3, 0, 1, 1, NULL, 1, NULL, 'visa')"
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(TEST_DB, 15, true, WalletDatabase.MIGRATION_14_15)
        assertEquals("40.00", queryString(db, "SELECT amount FROM person_debts WHERE transactionId = 't' AND expenseId IS NULL AND isDeleted = 0"))
        assertEquals("7.50", queryString(db, "SELECT amount FROM debt_payments WHERE debtId = 'd' AND setOffId IS NULL"))
        assertEquals("visa", queryString(db, "SELECT debitCardId FROM recurring_transactions WHERE isSubscription = 0 AND trialEndsOn IS NULL AND previousAmount IS NULL"))
        for (table in listOf("savings_circles", "circle_members", "circle_payments", "loans", "loan_payments", "belongings", "belonging_values")) {
            assertEquals(table, "0", queryString(db, "SELECT COUNT(*) FROM $table"))
        }
        (SystemCategories.circleIds + SystemCategories.loanIds).forEach { id ->
            assertEquals("default", queryString(db, "SELECT userId FROM categories WHERE id = ?", id))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun testMigratedDatabaseOpensWithRoom() {
        helper.createDatabase(TEST_DB, 6).close()
        val migrations = arrayOf(
            WalletDatabase.MIGRATION_6_7, WalletDatabase.MIGRATION_7_8,
            WalletDatabase.MIGRATION_8_9, WalletDatabase.MIGRATION_9_10, WalletDatabase.MIGRATION_10_11,
            WalletDatabase.MIGRATION_11_12, WalletDatabase.MIGRATION_12_13, WalletDatabase.MIGRATION_13_14, WalletDatabase.MIGRATION_14_15
        )
        helper.runMigrationsAndValidate(TEST_DB, 15, true, *migrations).close()

        // Room validates the final schema against the entities when it opens the file
        val database = Room.databaseBuilder(context, WalletDatabase::class.java, TEST_DB)
            .addMigrations(*migrations)
            .build()
        val count = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM wallets").use { c ->
            c.moveToFirst(); c.getInt(0)
        }
        assertEquals(0, count)
        database.close()
    }

    companion object {
        private const val CREATION_DB = "creation-test"
    }

    @Test
    @Throws(IOException::class)
    fun testMigration4To5_categoryFieldsAreCorrect() {
        // Create database at version 4
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL("""
                CREATE TABLE IF NOT EXISTS categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    userId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    icon TEXT NOT NULL,
                    color TEXT NOT NULL,
                    type TEXT NOT NULL,
                    isDefault INTEGER NOT NULL DEFAULT 0,
                    isCustom INTEGER NOT NULL DEFAULT 0,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL DEFAULT 0
                )
            """)
            close()
        }

        // Run the migration
        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true,
            WalletDatabase.MIGRATION_4_5)

        // Get a specific category and verify its fields
        val cursor = db.query("SELECT * FROM categories WHERE id = 'income_salary' LIMIT 1")
        assertTrue("Should find income_salary category", cursor.moveToFirst())

        val name = cursor.getString(cursor.getColumnIndex("name"))
        val icon = cursor.getString(cursor.getColumnIndex("icon"))
        val color = cursor.getString(cursor.getColumnIndex("color"))
        val type = cursor.getString(cursor.getColumnIndex("type"))
        val userId = cursor.getString(cursor.getColumnIndex("userId"))
        val isDefault = cursor.getInt(cursor.getColumnIndex("isDefault"))
        val isCustom = cursor.getInt(cursor.getColumnIndex("isCustom"))
        val isDeleted = cursor.getInt(cursor.getColumnIndex("isDeleted"))

        assertEquals("Name should be Salary", "Salary", name)
        assertEquals("Icon should be 💼", "💼", icon)
        assertEquals("Color should be #4CAF50", "#4CAF50", color)
        assertEquals("Type should be INCOME", "INCOME", type)
        assertEquals("UserId should be default", "default", userId)
        assertEquals("isDefault should be 1", 1, isDefault)
        assertEquals("isCustom should be 0", 0, isCustom)
        assertEquals("isDeleted should be 0", 0, isDeleted)

        cursor.close()
        db.close()
    }
}

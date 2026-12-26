package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.Recurrence
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.domain.util.isStorableDate
import com.youssefsolh.personalwallet.longuse.Books
import com.youssefsolh.personalwallet.longuse.currenciesAsText
import com.youssefsolh.personalwallet.longuse.withoutIds
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import java.io.File
import java.math.BigDecimal
import java.util.Calendar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Databases of every earlier version, as that version wrote them, with what can be in them after a
 * year of use: they arrive complete, all sums are right, and the app goes on with them.
 */
@RunWith(RobolectricTestRunner::class)
class OldVersionsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A database without Room, with the tables of version [number] and what people had in them by then. */
    private inner class OldDatabase(val number: Int, val name: String = "version_$number") {
        private val file = context.getDatabasePath(name)
        private val columns = mutableMapOf<String, List<String>>()
        private lateinit var opened: SQLiteDatabase

        fun make(fill: OldDatabase.() -> Unit) {
            file.parentFile!!.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
                opened = database
                database.beginTransaction()
                makeTables()
                fill()
                if (number >= 11) countOpeningBalances()
                database.version = number
                database.setTransactionSuccessful()
                database.endTransaction()
            }
        }

        private fun makeTables() {
            // The first three versions had the tables of the fourth, and the very first knew no owners
            for (table in tablesOf(maxOf(number, FIRST_WITH_SCHEMA))) {
                val tableName = table.getString("tableName")
                val fields = table.getJSONArray("fields").let { all -> List(all.length()) { all.getJSONObject(it).getString("columnName") } }
                columns[tableName] = fields.filterNot { number == 1 && it == "userId" }
                val sql = table.getString("createSql").let { if (number == 1) it.replace("`userId` TEXT NOT NULL, ", "") else it }
                val indices = table.optJSONArray("indices")?.let { all -> List(all.length()) { all.getJSONObject(it).getString("createSql") } }
                (listOf(sql) + indices.orEmpty()).forEach { opened.execSQL(it.replace("\${TABLE_NAME}", tableName)) }
            }
        }

        /** From the eleventh version on it is written down what a wallet began with: what its entries leave unexplained. */
        private fun countOpeningBalances() {
            fun rows(query: String) = opened.rawQuery(query, null).use { row ->
                buildList { while (row.moveToNext()) add(List(row.columnCount) { row.getString(it) }) }
            }
            val entries = rows("SELECT type, amount, fromWalletId, toWalletId, destination_amount FROM transactions WHERE isDeleted = 0")
            for ((id, balance) in rows("SELECT id, balance FROM wallets")) {
                val opening = entries.fold(BigDecimal(balance)) { rest, (type, amount, from, to, arrived) ->
                    val leaves = if (type != "INCOME" && from == id) BigDecimal(amount) else BigDecimal.ZERO
                    val arrives = if (type != "EXPENSE" && to == id) BigDecimal(arrived ?: amount) else BigDecimal.ZERO
                    rest + leaves - arrives
                }
                opened.execSQL("UPDATE wallets SET openingBalance = ? WHERE id = ?", arrayOf(opening.toPlainString(), id))
            }
        }

        /** Leaves out what this version had no place for yet. */
        fun insert(table: String, vararg values: Pair<String, Any?>) {
            val known = columns[table] ?: return
            val used = values.filter { (column, _) -> column in known }
            val sql = "INSERT INTO $table (${used.joinToString { it.first }}) VALUES (${used.joinToString { "?" }})"
            opened.execSQL(sql, used.map { it.second }.toTypedArray())
        }

        fun wallet(id: String, balance: String, currency: String = "USD", name: String = id, owner: String = ME, isDeleted: Boolean = false) = insert(
            "wallets", "id" to id, "userId" to owner, "name" to name, "balance" to balance, "currency" to currency,
            "createdAt" to 1_700_000_000_000L, "updatedAt" to 1_750_000_000_000L, "isDeleted" to if (isDeleted) 1 else 0,
            "openingBalance" to "0", "kind" to "NORMAL", "isInTotal" to 1, "isEveryday" to 1
        )

        fun entry(
            id: String, type: String, amount: String, from: String?, to: String?, category: String = if (type == "TRANSFER") "default" else "food",
            owner: String = ME, currency: String = "USD", arrived: String? = null, description: String = id, isDeleted: Boolean = false,
            isDebt: Boolean = false, settledBy: String? = null, time: Long = 1_740_000_000_000L
        ) = insert(
            "transactions", "id" to id, "userId" to owner, "amount" to amount, "type" to type, "description" to description, "categoryId" to category,
            "fromWalletId" to from, "toWalletId" to to, "isDebt" to if (isDebt) 1 else 0, "debtSettled" to if (settledBy != null) 1 else 0,
            "relatedTransactionId" to settledBy, "timestamp" to time, "createdAt" to time, "updatedAt" to time, "isDeleted" to if (isDeleted) 1 else 0,
            "original_currency" to currency, "default_currency" to "USD", "amount_in_default_currency" to amount, "exchange_rate" to "1.0",
            "destination_amount" to if (type == "TRANSFER") arrived ?: amount else null, "isChecked" to 0
        )

        fun category(id: String, name: String = id, owner: String = ME, isBuiltIn: Boolean = false, type: String = "EXPENSE", isDeleted: Boolean = false) = insert(
            "categories", "id" to id, "userId" to owner, "name" to name, "icon" to "🍎", "color" to "#4CAF50", "type" to type,
            "isDefault" to if (isBuiltIn) 1 else 0, "isCustom" to if (isBuiltIn) 0 else 1, "createdAt" to 1L, "updatedAt" to 1L,
            "isDeleted" to if (isDeleted) 1 else 0
        )

        fun currency(code: String, rate: String, isDefault: Boolean = false) = insert(
            "currencies", "code" to code, "name" to code, "symbol" to code, "exchange_rate_to_default" to rate, "is_default" to if (isDefault) 1 else 0,
            "is_system_currency" to if (isDefault) 1 else 0, "is_manual_rate" to 0, "created_at" to 1L, "updated_at" to 1L, "last_rate_update" to 1L,
            "decimals" to CurrencyDecimals.of(code), "uses_second_rate" to 0
        )

        /** What the version itself put into a new database, for [owner] when a restore had been there. */
        fun builtIn(owner: String = "default") {
            DefaultCategories.getDefaultCategories().filter { it.id != DefaultCategories.INTEREST }.forEach { category(it.id, it.name, owner, isBuiltIn = true, type = it.type.name) }
            if (number >= 8) {
                SystemCategories.all().filter { it.id !in SystemCategories.bookedElsewhereIds || number >= 10 && it.id in SystemCategories.personDebtIds }
                    .forEach { category(it.id, it.name, "default", isBuiltIn = true, type = it.type.name) }
            }
        }

        /** Every row as it was before the update, by table. */
        fun rows(): Map<String, List<Map<String, String?>>> = SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            columns.mapValues { (table, _) ->
                database.rawQuery("SELECT * FROM $table", null).use { row ->
                    buildList { while (row.moveToNext()) add(row.columnNames.indices.associate { row.getColumnName(it) to row.getString(it) }) }
                }
            }
        }
    }

    private fun tablesOf(version: Int): List<JSONObject> =
        JSONObject(File("schemas/${WalletDatabase::class.java.name}/$version.json").readText()).getJSONObject("database").getJSONArray("entities")
            .let { all -> List(all.length()) { all.getJSONObject(it) } }

    /** Everything that can be there, also what no version should have left behind. */
    private fun OldDatabase.aYear() {
        builtIn()
        category("food", "Food")
        category("gone", "Old hobby", isDeleted = true)
        currency("USD", "1.0", isDefault = true)
        currency("EUR", "0.92")
        currency("LBP", "89500.0")
        currency("KWD", "0.307")

        // The first versions calculated with floating point numbers when somebody typed: 12500000 became 1.25E+7
        wallet("cash", "1.25E+7", "LBP", name = "Cash")
        wallet("bank", "10.005", name = "")
        wallet("euro", "-15.5", "EUR", name = "Zürich 🏦")
        wallet("dinar", "3.255", "KWD")
        // A currency that nobody has added, or that was deleted since
        wallet("pounds", "7", "GBP")
        wallet("deleted", "99.9", isDeleted = true)
        entry("salary", "INCOME", "2.0E+7", null, "cash", currency = "LBP", category = "income_salary")
        entry("rent", "EXPENSE", "7500000.0", "cash", null, currency = "LBP", category = "gone")
        entry("coffee", "EXPENSE", "3.333333333333333", "bank", null, description = "")
        entry("undone", "EXPENSE", "1000.0", "bank", null, isDeleted = true)
        entry("move", "TRANSFER", "10.0", "bank", "euro", arrived = "9.20")
        entry("from nowhere", "TRANSFER", "50.0", "deleted", "bank")
        entry("into nothing", "TRANSFER", "5.0", "bank", "a wallet that is not even marked as deleted")
        entry("of a deleted wallet", "EXPENSE", "8.0", "deleted", null)
        entry("of pounds", "EXPENSE", "2.0", "pounds", null, currency = "GBP")
        entry("lent", "TRANSFER", "20.0", "bank", "dinar", arrived = "6.140", isDebt = true, settledBy = "settled")
        entry(
            "settled", "TRANSFER", "6.140", "dinar", "bank", category = "settlement", currency = "KWD", arrived = "20.0",
            description = "Debt Settlement: lent"
        )
        entry("still lent", "TRANSFER", "1.0", "bank", "dinar", arrived = "0.307", isDebt = true)
        entry("long ago", "INCOME", "1.0", null, "bank", category = "income_other", time = 0L)

        insert(
            "budgets", "id" to "b", "userId" to ME, "categoryId" to "food", "amount" to "300.00", "currency" to "USD", "createdAt" to 1L, "updatedAt" to 1L,
            "period" to "MONTH", "carriesOver" to 0
        )
        insert(
            "recurring_transactions", "id" to "r", "userId" to ME, "amount" to "15.00", "type" to "EXPENSE", "description" to "Internet",
            "categoryId" to "expense_internet", "fromWalletId" to "bank", "toWalletId" to null, "frequency" to "MONTHLY", "startDate" to 1_735_600_000_000L,
            "nextIndex" to 3, "isPaused" to 1, "createdAt" to 1L, "updatedAt" to 1L, "asksFirst" to 0
        )
        insert(
            "debit_cards", "id" to "visa", "userId" to ME, "walletId" to "bank", "name" to "Visa", "expiry" to 202811, "isActive" to 1,
            "createdAt" to 1L, "updatedAt" to 1L, "isDeleted" to 0
        )
        if (number >= 10) entry("debt", "EXPENSE", "40.00", "bank", null, category = "debt_lent", description = "Sam")
        for ((id, transaction) in listOf("d" to "debt", "a debt whose wallet is gone" to "an entry that is gone")) insert(
            "person_debts", "id" to id, "userId" to ME, "person" to id, "direction" to "LENT", "amount" to "40.00", "currency" to "USD",
            "description" to "", "date" to 5L, "dueDate" to null, "transactionId" to transaction, "createdAt" to 1L, "updatedAt" to 1L
        )
        insert(
            "debt_payments", "id" to "p", "userId" to ME, "debtId" to "d", "amount" to "15.5", "date" to 6L, "transactionId" to null, "createdAt" to 1L
        )

        // Somebody else, from the time when the app had accounts
        wallet("guest", "5.0", owner = GUEST)
        entry("of a guest", "EXPENSE", "1.0", "guest", null, owner = GUEST, category = "expense_food")
    }

    private fun update(old: OldDatabase): AppWithoutScreens = AppWithoutScreens(folder.newFolder(), old.name)

    private fun BigDecimal.plain() = stripTrailingZeros().toPlainString()

    @Test
    fun `whatever was there arrives, and every balance follows from its history`() {
        for (version in 1..14) {
            val old = OldDatabase(version).apply { make { aYear() } }
            val before = old.rows()
            update(old).use { app ->
                val now = before.keys.associateWith { app.rows("SELECT * FROM $it") }
                for ((table, rows) in before) {
                    val key = if (table == "currencies") "code" else "id"
                    val arrived = now.getValue(table).associateBy { it[key] }
                    for (row in rows) {
                        // Has a test of its own below
                        if (row["isDefault"] == "1") continue
                        val same = arrived[row[key]] ?: throw AssertionError("Version $version: lost from $table: $row")
                        // An owner is a later idea, and what an entry was worth on its day is worked out again
                        val changing = setOf("userId", "updatedAt", "original_currency", "default_currency", "amount_in_default_currency", "exchange_rate")
                        val kept = row.keys - changing
                        assertWithMessage("Version $version, $table").that(kept.associateWith { same[it] }).isEqualTo(kept.associateWith { row[it] })
                    }
                }
                requireBalancesFollow(app, version)
            }
        }
    }

    private fun requireBalancesFollow(app: AppWithoutScreens, version: Int) {
        val entries = app.rows("SELECT * FROM transactions WHERE isDeleted = 0")
        for (wallet in app.rows("SELECT * FROM wallets")) {
            var sum = BigDecimal(wallet["openingBalance"])
            for (entry in entries) {
                val amount = BigDecimal(entry["amount"])
                if (entry["type"] != "INCOME" && entry["fromWalletId"] == wallet["id"]) sum -= amount
                if (entry["type"] != "EXPENSE" && entry["toWalletId"] == wallet["id"]) sum += entry["destination_amount"]?.let(::BigDecimal) ?: amount
            }
            assertWithMessage("Version $version, ${wallet["id"]}").that(sum).isEquivalentAccordingToCompareTo(BigDecimal(wallet["balance"]))
        }
    }

    @Test
    fun `every entry can be changed and deleted afterwards, and every balance is right`() = runBlocking {
        for (version in 1..14) {
            val old = OldDatabase(version).apply { make { aYear() } }
            update(old).use { app ->
                app.owner.id()
                val entries = app.transactions.getAllTransactions().first()
                // From the first version all of it is the owner's: it knew nobody else
                assertWithMessage("Version $version").that(entries.map { it.id }).containsAtLeast("salary", "coffee", "move", "from nowhere", "of pounds")
                for (entry in entries) {
                    if (entry.categoryId in SystemCategories.personDebtIds) continue
                    app.updateTransaction(entry, entry.copy(description = "changed")).getOrThrow()
                    val isTied = entries.any { it.debtSettled && (it.id == entry.id || it.relatedTransactionId == entry.id) }
                    if (!isTied) app.updateTransaction(entry, entry.copy(amount = BigDecimal("12.34"))).getOrThrow()
                    assertWithMessage("Version $version, after changing ${entry.id}").that(app.checkBalances().getOrThrow()).isEmpty()
                }
                val bank = app.wallets.getWalletById("bank")!!
                app.addTransaction(
                    Transaction(
                        id = "new", amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
                        fromWalletId = "bank", toWalletId = null
                    )
                ).getOrThrow()
                assertThat(app.wallets.getWalletById("bank")!!.balance.plain()).isEqualTo((bank.balance - BigDecimal.ONE).plain())
                // Settlements first: a settled debt can't be deleted before
                for (entry in app.transactions.getAllTransactions().first().sortedBy { it.debtSettled }) {
                    if (entry.categoryId !in SystemCategories.personDebtIds) app.deleteTransaction(entry).getOrThrow()
                }
                assertWithMessage("Version $version, after deleting all").that(app.checkBalances().getOrThrow()).isEmpty()
                // Nothing but what the debt with Sam has taken
                val left = app.wallets.getAllWallets().first().filterNot { it.id == "bank" && version >= 10 }
                assertWithMessage("Version $version").that(left.map { it.balance.plain() }).isEqualTo(left.map { it.openingBalance.plain() })
            }
        }
    }

    @Test
    fun `a backup of it brings the same into another phone and back`() = runBlocking {
        for (version in 1..14) {
            val old = OldDatabase(version).apply { make { aYear() } }
            update(old).use { app ->
                val backup = BackupFormat.encode(app.backups.createBackup().getOrThrow())
                val content = BackupFormat.decode(backup).withoutIds()
                AppWithoutScreens(folder.newFolder(), "other_phone_$version").use { other ->
                    other.backups.restoreBackup(BackupFormat.decode(backup)).getOrThrow()
                    assertWithMessage("Version $version").that(other.backups.createBackup().getOrThrow().withoutIds()).containsExactlyElementsIn(content)
                    assertThat(other.checkBalances().getOrThrow()).isEmpty()
                }
                val before = Books.of(app)
                app.backups.restoreBackup(BackupFormat.decode(backup)).getOrThrow()
                assertWithMessage("Version $version").that(app.backups.createBackup().getOrThrow().withoutIds()).containsExactlyElementsIn(content)
                app.backups.undoRestore().getOrThrow()
                before.requireSame(Books.of(app), "Version $version, after undoing a restore")
            }
        }
    }

    /** Only the last versions before this one kept what a restore replaced. */
    @Test
    fun `a restore from just before the update can still be undone`() = runBlocking {
        val old = OldDatabase(10).apply {
            make {
                builtIn()
                currency("USD", "1.0", isDefault = true)
                wallet("before", "93.0", owner = "replaced_by_restore:$ME")
                entry("lunch", "EXPENSE", "7.0", "before", null, owner = "replaced_by_restore:$ME", category = "expense_food")
                wallet("restored", "1.0")
            }
        }
        update(old).use { app ->
            app.preferences.setRestoreTime(ME, System.currentTimeMillis())
            assertThat(app.wallets.getAllWallets().first().map { it.id }).containsExactly("restored")

            app.backups.undoRestore().getOrThrow()

            val wallet = app.wallets.getAllWallets().first().single()
            assertThat(listOf(wallet.id, wallet.openingBalance.plain(), wallet.balance.plain())).containsExactly("before", "100", "93").inOrder()
            assertThat(app.transactions.getAllTransactions().first().map { it.id }).containsExactly("lunch")
            Books.of(app).requireSound()
        }
    }

    /** What the formats before this one had no place for. The first one is a file of its own in BackupFormatTest. */
    @Test
    fun `a file of an earlier format brings all that it knew`() = runBlocking {
        val later = mapOf(
            "wallets" to listOf("openingBalance", "currencyDecimals", "kind", "goalAmount", "goalDate", "isInTotal"),
            "transactions" to listOf("importId", "isChecked"), "categories" to listOf("parentId"), "currencies" to listOf("decimals"),
            "budgets" to listOf("period", "startDate", "carriesOver"), "recurring" to listOf("endDate", "asksFirst")
        )
        val fifth = mapOf(
            "wallets" to listOf("creditLimit", "statementDay", "dueDay"), "transactions" to listOf("parts", "tags"),
            "currencies" to listOf("secondRate", "usesSecondRate"), "recurring" to listOf("instalmentTotal")
        )
        val sixth = mapOf(
            "wallets" to listOf(
                "accountType", "interestRate", "interestEvery", "interestDay", "interestMonth", "interestSettledUntil", "isEveryday", "lowBalance", "cardReminders", "openingOnBill"
            ),
            "transactions" to listOf("debitCardId")
        )
        val seventh = mapOf("recurring" to listOf("debitCardId"))
        val eighth = mapOf(
            "wallets" to listOf("checkedUntil"), "transactions" to listOf("sharedTotal"), "personDebts" to listOf("expenseId", "isDeleted"),
            "debtPayments" to listOf("setOffId"),
            "recurring" to listOf("isSubscription", "trialEndsOn", "previousAmount", "amountChangedOn")
        )
        val lists = listOf("budgets", "recurring", "personDebts", "debtPayments")
        // The app of the eighth database wrote the second format, that of the tenth the third, and so on
        for ((version, format) in listOf(8 to "2", 10 to "3", 11 to "4", 12 to "5", 13 to "6", 14 to "7")) {
            val old = OldDatabase(version).apply { make { aYear() } }
            update(old).use { app ->
                val backup = app.backups.createBackup().getOrThrow()
                val file = JSONObject(BackupFormat.encode(backup)).put("version", format).apply {
                    listOf("circles", "circleMembers", "circlePayments", "loans", "loanPayments", "belongings", "belongingValues").forEach(::remove)
                    if (format < "7") remove("reminders")
                    if (format < "6") remove("debitCards")
                    if (format < "4") remove("attachments")
                    if (format == "2") lists.forEach(::remove)
                    val unknown = eighth.entries + (if (format < "7") seventh.entries else emptySet()) + (if (format < "6") sixth.entries else emptySet()) + (if (format < "5") fifth.entries else emptySet()) + if (format < "4") later.entries else emptySet()
                    for ((list, fields) in unknown) {
                        val rows = optJSONArray(list) ?: continue
                        for (i in 0 until rows.length()) fields.forEach(rows.getJSONObject(i)::remove)
                    }
                }
                AppWithoutScreens(folder.newFolder(), "other_phone_$version").use { other ->
                    other.backups.restoreBackup(BackupFormat.decode(file.toString())).getOrThrow()
                    val arrived = other.backups.createBackup().getOrThrow()
                    assertWithMessage("Format $format").that(arrived.withoutIds()).containsExactlyElementsIn(backup.withoutIds())
                    assertWithMessage("Format $format").that(arrived.currenciesAsText()).containsExactlyElementsIn(backup.currenciesAsText())
                    Books.of(other).requireSameSums(Books.of(app))
                }
            }
        }
    }

    private fun Books.requireSameSums(other: Books) = assertThat(sum(entries)).isEqualTo(other.sum(other.entries))

    /** There was no limit for what could be typed. A backup is made all the same, and says what is not in it. */
    @Test
    fun `amounts beyond every limit arrive, and can be put right`() = runBlocking {
        val old = OldDatabase(10).apply {
            make {
                builtIn()
                currency("USD", "1.0", isDefault = true)
                wallet("bank", "-1.999999999999999E+20")
                entry("slip", "EXPENSE", "1.0E+20", "bank", null)
                entry("another slip", "EXPENSE", "1.0E+20", "bank", null)
            }
        }
        update(old).use { app ->
            app.owner.id()
            assertThat(app.checkBalances().getOrThrow()).isEmpty()
            val first = app.backups.createBackup().getOrThrow()
            assertThat(BackupFormat.decode(BackupFormat.encode(first)).run { transactions.size to wallets.size }).isEqualTo(0 to 1)
            assertThat(first.flaws.filter { it.kind == RecordKind.TRANSACTION }.map { it.name to it.isLeftOut })
                .containsExactly("slip" to true, "another slip" to true)
            assertThat(app.backups.observeFlaws().first()).isEqualTo(first.flaws)

            val (slip, another) = app.transactions.getAllTransactions().first()
            app.updateTransaction(slip, slip.copy(amount = BigDecimal("100.00"))).getOrThrow()
            app.deleteTransaction(another).getOrThrow()

            assertThat(app.wallets.getWalletById("bank")!!.balance.plain()).isEqualTo("99900")
            assertThat(BackupFormat.decode(BackupFormat.encode(app.backups.createBackup().getOrThrow())).transactions).hasSize(1)
            assertThat(app.backups.observeFlaws().first()).isEmpty()
        }
        Unit
    }

    // What the forms of 0.7.0 could make at their limits

    private val firstDay = 0L.atYear(1900, Calendar.JANUARY, 1)
    private val lastDay = 0L.atYear(2100, Calendar.DECEMBER, 31)
    private val mostTyped = "9".repeat(Limits.TYPED_DIGITS)

    private fun Long.atYear(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance().apply { timeInMillis = this@atYear; set(year, month, day, 12, 0, 0) }.timeInMillis

    /** As 0.7.0 counted the dates of a rule back when its frequency was changed. It asked for no limit. */
    private fun ruleOfSeven(next: Long, frequency: RecurrenceFrequency, done: Int, rest: Int?): RecurringTransaction {
        val counted = Recurrence.date(next, frequency, -done)
        val isPossible = Recurrence.date(counted, frequency, done) == next
        return RecurringTransaction(
            id = "$next $frequency $done $rest", amount = BigDecimal("1.00"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
            fromWalletId = "bank", toWalletId = null, frequency = frequency, startDate = if (isPossible) counted else next, nextIndex = if (isPossible) done else 0,
            createdAt = 1L, updatedAt = 1L, endDate = rest?.let { Recurrence.date(next, frequency, it - 1) }
        )
    }

    private fun rulesOfSeven(now: Long): List<RecurringTransaction> {
        val paused = listOf(firstDay, lastDay).flatMap { next ->
            RecurrenceFrequency.entries.flatMap { frequency ->
                listOf(0, 3, 127, 200, 999).flatMap { done ->
                    listOf(null, 1, RuleSchedule.mostTimes(frequency)).map { ruleOfSeven(next, frequency, done, it).copy(isPaused = next == firstDay) }
                }
            }
        }
        val due = RecurrenceFrequency.entries.flatMap { frequency ->
            listOf(3, 200, 999).flatMap { done -> listOf(null, 1, 10).map { ruleOfSeven(now, frequency, done, it) } }
        }
        return paused + due + listOf(
            // It took over the number of a daily one as well
            ruleOfSeven(lastDay, RecurrenceFrequency.YEARLY, 0, 1_000).copy(id = LONG), ruleOfSeven(now, RecurrenceFrequency.YEARLY, 200, 1_000).copy(id = LONG_TOO),
            ruleOfSeven(now, RecurrenceFrequency.YEARLY, 200, 10).copy(id = "bill", asksFirst = true),
            ruleOfSeven(lastDay, RecurrenceFrequency.MONTHLY, 0, 99).copy(id = "instalments", amount = BigDecimal(mostTyped), instalmentTotal = BigDecimal(mostTyped) * BigDecimal(99))
        )
    }

    private fun OldDatabase.atTheLimits(rules: List<RecurringTransaction>) {
        builtIn()
        category("c", "n".repeat(Limits.NAME_LENGTH))
        currency("USD", "1.0", isDefault = true)
        currency("KWD", "0." + "0".repeat(Limits.STORED_DECIMALS - 1) + "1")
        insert(
            "currencies", "code" to "XYZ", "name" to "n".repeat(Limits.NAME_LENGTH), "symbol" to "n".repeat(Limits.SYMBOL_LENGTH), "exchange_rate_to_default" to mostTyped,
            "is_default" to 0, "is_system_currency" to 0, "is_manual_rate" to 1, "created_at" to 1L, "updated_at" to 1L, "last_rate_update" to null,
            "decimals" to CurrencyDecimals.CHOICES.last, "second_rate" to mostTyped, "uses_second_rate" to 1
        )
        wallet("bank", "1000.00")
        wallet("rich", "$mostTyped.99")
        wallet("poor", "-$mostTyped.99")
        wallet("odd", "$mostTyped.9999", "XYZ")
        for ((id, day) in listOf("first" to firstDay, "last" to lastDay)) {
            insert(
                "wallets", "id" to "goal $id", "userId" to ME, "name" to "n", "balance" to "0", "currency" to "USD", "createdAt" to 1L, "updatedAt" to 1L,
                "isDeleted" to 0, "openingBalance" to "0", "kind" to "SAVINGS", "goalAmount" to "$mostTyped.99", "goalDate" to day, "isInTotal" to 0, "isEveryday" to 0
            )
            entry(id, "EXPENSE", "$mostTyped.99", "rich", null, category = "c", description = "n".repeat(Limits.DESCRIPTION_LENGTH), time = day)
            insert(
                "person_debts", "id" to id, "userId" to ME, "person" to "n".repeat(Limits.NAME_LENGTH), "direction" to "LENT", "amount" to "$mostTyped.99",
                "currency" to "USD", "description" to "n".repeat(Limits.DESCRIPTION_LENGTH), "date" to day, "dueDate" to day, "transactionId" to null,
                "createdAt" to 1L, "updatedAt" to 1L
            )
            insert("debt_payments", "id" to id, "userId" to ME, "debtId" to id, "amount" to "0.01", "date" to day, "transactionId" to null, "createdAt" to 1L)
            insert(
                "budgets", "id" to id, "userId" to ME, "categoryId" to if (id == "first") "c" else "expense_food", "amount" to "$mostTyped.99", "currency" to "USD",
                "createdAt" to 1L, "updatedAt" to 1L, "period" to "TWO_WEEKS", "startDate" to day, "carriesOver" to 1
            )
            insert(
                "debit_cards", "id" to id, "userId" to ME, "walletId" to "bank", "name" to "n".repeat(Limits.NAME_LENGTH), "expiry" to if (id == "first") 200001 else 209912,
                "isActive" to 1, "createdAt" to 1L, "updatedAt" to 1L, "isDeleted" to 0
            )
        }
        // The last date that is read from the file of a bank, and the smallest amount
        entry("imported", "INCOME", "0.0001", null, "odd", currency = "XYZ", category = "income_other", time = 0L.atYear(2199, Calendar.DECEMBER, 31))
        insert(
            "wallets", "id" to "card", "userId" to ME, "name" to "n", "balance" to "0", "currency" to "USD", "createdAt" to 1L, "updatedAt" to 1L, "isDeleted" to 0,
            "openingBalance" to "0", "kind" to "CARD", "isInTotal" to 1, "creditLimit" to "$mostTyped.99", "statementDay" to 31, "dueDay" to 1, "isEveryday" to 0,
            "openingOnBill" to "$mostTyped.99"
        )
        insert(
            "wallets", "id" to "savings", "userId" to ME, "name" to "n", "balance" to "0", "currency" to "USD", "createdAt" to 1L, "updatedAt" to 1L, "isDeleted" to 0,
            "openingBalance" to "0", "kind" to "NORMAL", "isInTotal" to 1, "accountType" to "SAVINGS_ACCOUNT", "interestRate" to "100", "interestEvery" to "YEAR",
            "interestDay" to 31, "interestMonth" to 12, "isEveryday" to 0, "lowBalance" to "$mostTyped.99"
        )
        insert(
            "attachments", "id" to "photo", "userId" to ME, "recordId" to "first", "fileName" to "photo", "fileKey" to "k".repeat(44), "checksum" to "c".repeat(64),
            "size" to 1L, "createdAt" to 1L
        )
        for (rule in rules) insert(
            "recurring_transactions", "id" to rule.id, "userId" to ME, "amount" to rule.amount.toPlainString(), "type" to rule.type.name, "description" to rule.description,
            "categoryId" to rule.categoryId, "fromWalletId" to rule.fromWalletId, "toWalletId" to null, "frequency" to rule.frequency.name, "startDate" to rule.startDate,
            "nextIndex" to rule.nextIndex, "isPaused" to if (rule.isPaused) 1 else 0, "createdAt" to 1L, "updatedAt" to 1L, "endDate" to rule.endDate,
            "asksFirst" to if (rule.asksFirst) 1 else 0, "instalmentTotal" to rule.instalmentTotal?.toPlainString()
        )
    }

    /** What a user can see of it: when it comes next and for how long. */
    private fun RecurringTransaction.course() = listOf(frequency, nextDate, times?.minus(nextIndex), endDate, isPaused, hasEnded)

    /** The checks at the door came with 0.8.0. What has been in for long must not be stopped by them later, in the middle of something else. */
    @Test
    fun `whatever the forms of the last version could make, everything goes on with it`() = runBlocking<Unit> {
        val now = System.currentTimeMillis()
        val made = rulesOfSeven(now)
        assertThat(made.count { !it.startDate.isStorableDate() }).isAtLeast(20)
        val old = OldDatabase(14).apply { make { atTheLimits(made) } }
        // So that a table that is new to it is not forgotten
        assertThat(old.rows().filterValues { it.isEmpty() }.keys).isEmpty()
        update(old).use { app ->
            app.owner.id()
            suspend fun rules() = app.recurring.getAll().first()
            suspend fun courses() = rules().associate { it.id to it.course() }
            val long = listOf(LONG, LONG_TOO).associateWith { id -> checkNotNull(app.recurring.getById(id)) }
            for ((id, rule) in long) {
                assertThat(rule.nextDate).isEqualTo(made.single { it.id == id }.nextDate)
                assertThat(rule.runsNumberOfTimes).isTrue()
                assertThat(rule.endDate).isGreaterThan(0L.atYear(2198, Calendar.JANUARY, 1))
            }
            val expected = made.associate { it.id to (long[it.id] ?: it).course() }
            assertThat(courses()).isEqualTo(expected)

            // Another phone sees the same, and there is nothing to put right
            val backup = app.backups.createBackup().getOrThrow()
            assertThat(backup.flaws).isEmpty()
            AppWithoutScreens(folder.newFolder(), "other_phone").use { other ->
                other.backups.restoreBackup(BackupFormat.decode(BackupFormat.encode(backup))).getOrThrow()
                assertThat(other.recurring.getAll().first().map { it.course() }).containsExactlyElementsIn(expected.values)
            }

            val skipped = app.answerBacklog.skipAll(now).getOrThrow()
            assertThat(skipped.byRule).hasSize(made.count { it.isDue(now) && !it.asksFirst })
            app.answerBacklog.undoSkipAll(skipped, now).getOrThrow()
            assertThat(courses()).isEqualTo(expected)
            assertThat(app.addDue(now).getOrThrow()).isAtLeast(skipped.byRule.size)
            assertThat(app.answerBill.skip("bill", app.recurring.getById("bill")!!.nextIndex, now).getOrThrow()).isTrue()

            for (rule in rules()) {
                suspend fun stored() = app.recurring.getById(rule.id)!!
                suspend fun save(change: RecurringTransaction, keepSchedule: Boolean) {
                    // As the form shows them: the dates are those of the rule before the change
                    val shown = stored()
                    val most = shown.nextIndex + RuleSchedule.mostTimes(change.frequency)
                    val times = shown.times?.takeIf { shown.runsNumberOfTimes }?.let { if (change.frequency == shown.frequency) it else minOf(it, most) }
                    app.saveRule.update(change.copy(startDate = shown.nextDate), keepSchedule, now, times, isDateKept = true)
                        .getOrElse { throw AssertionError("${rule.id} to ${change.frequency}, paused: ${change.isPaused}", it) }
                }
                save(stored().copy(description = "renamed"), keepSchedule = true)
                assertWithMessage(rule.id).that(stored().course()).isEqualTo(rule.course())
                save(stored().copy(isPaused = true), keepSchedule = true)
                if (rule.instalmentTotal == null) RecurrenceFrequency.entries.forEach { save(stored().copy(frequency = it), keepSchedule = false) }
                if (rule.nextDate > now - 1) save(stored().copy(isPaused = false), keepSchedule = true)
                val last = stored()
                app.recurring.delete(rule.id)
                app.recurring.insert(last)
                assertWithMessage(rule.id).that(stored().course()).isEqualTo(last.course())
            }

            for (wallet in app.wallets.getAllWallets().first()) app.editWallet(wallet.id, "renamed", null, wallet.currency).getOrThrow()
            for (category in app.categories.getAllCategoriesIncludingDeleted().first().filter { it.id == "c" }) app.updateCategory(category.copy(name = "renamed"))
            for (currency in app.currencies.getAllCurrencies().first()) app.currencies.updateCurrency(currency.copy(symbol = "s"))
            for (budget in app.budgets.getBudgets().first()) app.saveBudget(budget.copy(carriesOver = false), now).getOrThrow()
            for (card in app.debitCards.observe().first()) app.debitCards.edit(card.id, "renamed", card.expiry, isActive = false).getOrThrow()
            for (debt in app.debts.getAll().first().map { it.debt }) {
                app.personDebts.edit(debt.id, "renamed", "", debt.dueDate).getOrThrow()
                val payment = app.personDebts.addPayment(debt.id, BigDecimal("0.01"), debt.date, "bank").getOrThrow()
                app.personDebts.restorePayment(app.personDebts.deletePayment(debt.id, payment.id).getOrThrow()!!).getOrThrow()
            }
            for (entry in app.transactions.getAllTransactions().first().filter { it.id in setOf("first", "last", "imported") }) {
                app.updateTransaction(entry, entry.copy(description = "renamed")).getOrThrow()
                val changed = app.transactions.getTransactionById(entry.id)!!
                app.undoDelete(app.deleteTransaction(changed).getOrThrow()!!).getOrThrow()
                app.updateTransaction(changed, changed.copy(amount = BigDecimal("1.00"))).getOrThrow()
            }
            assertThat(app.checkBalances().getOrThrow()).isEmpty()
            val after = app.backups.createBackup().getOrThrow()
            assertThat(after.flaws).isEmpty()
            BackupFormat.decode(BackupFormat.encode(after))
        }
    }

    /** Before there were releases a restore gave the built-in categories to whoever restored. */
    @Test
    fun `the built-in categories stay, whoever they belonged to`() = runBlocking {
        val builtIn = DefaultCategories.getDefaultCategories().map { it.id } + SystemCategories.ids
        for (version in 2..10) {
            val old = OldDatabase(version).apply {
                make {
                    builtIn(owner = ME)
                    currency("USD", "1.0", isDefault = true)
                    wallet("bank", "10.0")
                    entry("lunch", "EXPENSE", "5.0", "bank", null, category = "expense_food")
                }
            }
            update(old).use { app ->
                suspend fun known() = app.categories.getAllCategoriesIncludingDeleted().first().map { it.id }
                assertWithMessage("Version $version").that(known()).containsExactlyElementsIn(builtIn)

                app.backups.restoreBackup(app.backups.createBackup().getOrThrow()).getOrThrow()
                assertWithMessage("Version $version, after a restore").that(known()).containsExactlyElementsIn(builtIn)
                app.backups.deleteExpiredReplacedData(System.currentTimeMillis() + 8L * 24 * 60 * 60 * 1000)
                assertWithMessage("Version $version, a week later").that(known()).containsExactlyElementsIn(builtIn)
                app.runner.runInTransaction { app.userData.deleteEverything() }
                assertWithMessage("Version $version, after deleting all data").that(known()).containsExactlyElementsIn(builtIn)
            }
        }
    }

    @Test
    fun `built-in categories that got lost come back`() = runBlocking {
        val old = OldDatabase(10).apply {
            make {
                currency("USD", "1.0", isDefault = true)
                category("expense_food", "Food & Dining", isBuiltIn = true, owner = "replaced_by_restore:$ME")
                wallet("bank", "10.0")
                entry("lunch", "EXPENSE", "5.0", "bank", null, category = "expense_fuel")
            }
        }
        update(old).use { app ->
            assertThat(app.categories.getAllCategoriesIncludingDeleted().first().map { it.id })
                .containsExactlyElementsIn(DefaultCategories.getDefaultCategories().map { it.id } + SystemCategories.ids)
        }
        Unit
    }

    private companion object {
        const val FIRST_WITH_SCHEMA = 4
        const val ME = "109876543210987654321"
        const val GUEST = "guest_5f0c"
        const val LONG = "long"
        const val LONG_TOO = "long too"
    }
}

package com.youssefsolh.personalwallet.domain.exporting

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.testutil.FixedTime
import java.math.BigDecimal
import org.junit.Rule
import org.junit.Test

class ExportTablesTest {

    @get:Rule
    val time = FixedTime()

    private val currencies = listOf(
        Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
        Currency(
            code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"), createdAt = 1L,
            lastRateUpdate = time.at("2026-12-20T08:00")
        ),
        Currency(code = "KWD", name = "Kuwaiti Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal("0.307"), isManualRate = true, decimals = 3),
        Currency(code = "PTS", name = "Points", symbol = "P", exchangeRateToDefault = BigDecimal.ZERO, decimals = 0)
    )
    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("65"), openingBalance = BigDecimal("100"), currency = "USD")
    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal("10.5"), currency = "KWD", isInTotal = false)
    private val holiday = Wallet(
        id = "holiday", name = "🏖️ Holiday", balance = BigDecimal("30"), currency = "EUR", kind = WalletKind.SAVINGS, goalAmount = BigDecimal("900"),
        goalDate = time.at("2027-06-30T12:00")
    )
    private val bicycle =
        Wallet(id = "bicycle", name = "🚲 Bicycle", balance = BigDecimal.ZERO, currency = "USD", kind = WalletKind.FINISHED_GOAL, goalAmount = BigDecimal("50"))
    private val gone = Wallet(id = "gone", name = "Old account", balance = BigDecimal("7"), currency = "USD", isDeleted = true)

    private fun category(id: String, name: String, type: TransactionType = TransactionType.EXPENSE, parentId: String? = null, isDeleted: Boolean = false) =
        Category(id, name, "🍞", "#112233", type, isCustom = true, parentId = parentId, isDeleted = isDeleted)

    private val categories = SystemCategories.all() + listOf(
        category("salary", "Salary", TransactionType.INCOME), category("rent", "Rent"), category("car", "Car"), category("fuel", "Fuel", parentId = "car"),
        category("cigars", "Cigars", isDeleted = true)
    )

    private fun entry(id: String, day: String, amount: String, from: String? = "cash", to: String? = null, category: String = "rent", arrived: String? = null) =
        Transaction(
            id = id, amount = BigDecimal(amount), description = id, categoryId = category, fromWalletId = from, toWalletId = to, timestamp = time.at(day),
            type = if (from == null) TransactionType.INCOME else if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
            destinationAmount = arrived?.let { BigDecimal(it) }
        )

    private val history = listOf(
        entry("t1", "2026-10-31T23:59", "20"),
        entry("t2", "2026-11-01", "5"),
        entry("t3", "2026-11-15T10:00", "40", to = "holiday", category = SystemCategories.TRANSFER, arrived = "30"),
        entry("t4", "2026-11-30T23:59", "10.5", from = null, to = "bank", category = "salary"),
        entry("t5", "2026-12-01", "30", from = null, to = "cash", category = "salary")
    )
    private val november = ReportBuckets.Range(time.at("2026-11-01"), time.at("2026-12-01") - 1)

    private fun data(
        budgets: List<Budget> = emptyList(),
        recurring: List<RecurringTransaction> = emptyList(),
        debts: List<PersonDebtWithPayments> = emptyList(),
        walletOfTransaction: Map<String, String> = emptyMap(),
        photos: List<Attachment> = emptyList(),
        currencies: List<Currency> = this.currencies,
        debitCards: List<DebitCard> = emptyList()
    ) = ExportData(listOf(cash, bank, holiday, bicycle, gone), categories, currencies, budgets, recurring, debts, walletOfTransaction, photos, debitCards)

    private fun tables(data: ExportData, choice: ExportChoice = ExportChoice(), history: List<Transaction> = this.history) =
        ExportTables(data, choice, PlainWords).also { it.rowsOf(history) }

    private fun ExportTables.find(table: ExportTable) = others().single { it.table == table }

    /** The rows by the names of their columns, without empty cells. */
    private fun FilledTable.read() = rows.map { row -> columns.zip(row.plain()).filter { it.second.isNotEmpty() }.toMap() }
    private fun FilledTable.column(column: ExportColumn) = read().map { it[column] }

    @Test
    fun `without a period wallets have what they started with and what they hold now`() {
        val wallets = tables(data()).find(ExportTable.WALLETS)
        assertThat(wallets.read()).containsExactly(
            mapOf(
                ExportColumn.WALLET to "Cash", ExportColumn.STARTING_BALANCE to "100.00", ExportColumn.CURRENT_BALANCE to "65.00",
                ExportColumn.CURRENCY to "USD", ExportColumn.IS_IN_TOTAL to "YES"
            ),
            mapOf(
                ExportColumn.WALLET to "Bank", ExportColumn.STARTING_BALANCE to "0.000", ExportColumn.CURRENT_BALANCE to "10.500",
                ExportColumn.CURRENCY to "KWD", ExportColumn.IS_IN_TOTAL to "NO"
            )
        ).inOrder()
    }

    @Test
    fun `a credit card says its limit and its days, and a purchase in instalments its price`() {
        val visa = Wallet(
            id = "visa", name = "Visa", balance = BigDecimal("-50"), openingBalance = BigDecimal("-50"), currency = "USD", kind = WalletKind.CARD,
            creditLimit = BigDecimal("500"), statementDay = 5, dueDay = 20
        )
        // It was a card once
        val former = cash.copy(creditLimit = BigDecimal("9"), statementDay = 1)
        val tv = RecurringTransaction(
            id = "tv", amount = BigDecimal("33.33"), type = TransactionType.EXPENSE, description = "TV", categoryId = "rent", fromWalletId = "visa",
            toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at("2026-12-01"), endDate = time.at("2027-02-01"),
            instalmentTotal = BigDecimal("100")
        )
        val tables = tables(ExportData(listOf(former, visa), categories, currencies, recurring = listOf(tv, tv.copy(instalmentTotal = null))))
        val wallets = tables.find(ExportTable.WALLETS)
        assertThat(wallets.column(ExportColumn.CREDIT_LIMIT)).containsExactly(null, "500.00").inOrder()
        assertThat(wallets.column(ExportColumn.STATEMENT_DAY)).containsExactly(null, "5").inOrder()
        assertThat(wallets.column(ExportColumn.CARD_DUE_DAY)).containsExactly(null, "20").inOrder()
        assertThat(tables.find(ExportTable.RECURRING).column(ExportColumn.PRICE_IN_ALL)).containsExactly("-100.00", null).inOrder()
        // Who has none of this gets no empty columns
        assertThat(tables(data()).find(ExportTable.WALLETS).columns).doesNotContain(ExportColumn.CREDIT_LIMIT)
    }

    @Test
    fun `what the user has said about an account, and the debit card, come along`() {
        val savings = cash.copy(
            id = "savings", name = "Savings", accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("2.75"), isEveryday = false,
            lowBalance = BigDecimal("100")
        )
        val card = DebitCard("v", "cash", "Visa", isDeleted = true)
        val paid = history.first { it.type == TransactionType.EXPENSE }.copy(debitCardId = "v")
        val made = ExportTables(ExportData(listOf(cash, savings), categories, currencies, debitCards = listOf(card)), ExportChoice(), PlainWords)
        val row = made.transactions.columns.zip(made.rowsOf(listOf(paid)).first().plain()).toMap()
        assertThat(row[ExportColumn.DEBIT_CARD]).isEqualTo("Visa")
        val wallets = made.find(ExportTable.WALLETS)
        assertThat(wallets.column(ExportColumn.ACCOUNT_TYPE)).containsExactly(null, "SAVINGS_ACCOUNT").inOrder()
        assertThat(wallets.column(ExportColumn.IS_EVERYDAY)).containsExactly("YES", "NO").inOrder()
        assertThat(wallets.column(ExportColumn.LOW_BALANCE)).containsExactly(null, "100.00").inOrder()
        assertThat(wallets.column(ExportColumn.INTEREST_RATE)).containsExactly(null, "2.75").inOrder()
        // Who has none of this gets no empty columns
        assertThat(tables(data()).find(ExportTable.WALLETS).columns).containsNoneOf(ExportColumn.ACCOUNT_TYPE, ExportColumn.IS_EVERYDAY, ExportColumn.LOW_BALANCE)
    }

    @Test
    fun `with a period they have what was in them before and after it`() {
        // The transactions come from the beginning of the period to the last one there is
        val tables = tables(data(), ExportChoice(period = november), history.drop(1))
        val wallets = tables.find(ExportTable.WALLETS)
        assertThat(wallets.columns).doesNotContain(ExportColumn.STARTING_BALANCE)
        assertThat(wallets.column(ExportColumn.BALANCE_BEFORE)).containsExactly("80.00", "0.000").inOrder()
        assertThat(wallets.column(ExportColumn.BALANCE_AFTER)).containsExactly("35.00", "10.500").inOrder()
        assertThat(wallets.column(ExportColumn.CURRENT_BALANCE)).containsExactly("65.00", "10.500").inOrder()
        assertThat(tables.find(ExportTable.GOALS).column(ExportColumn.BALANCE_AFTER)).containsExactly("30.00", "0.00").inOrder()
    }

    @Test
    fun `only the transactions of the period become rows`() {
        val tables = ExportTables(data(), ExportChoice(period = november), PlainWords)
        val descriptions = tables.rowsOf(history.drop(1)).map { it.plain()[tables.transactions.columns.indexOf(ExportColumn.DESCRIPTION)] }
        assertThat(descriptions).containsExactly("t2", "t3", "t4").inOrder()
    }

    @Test
    fun `savings goals have a table of their own`() {
        assertThat(tables(data()).find(ExportTable.GOALS).read()).containsExactly(
            mapOf(
                ExportColumn.GOAL to "🏖️ Holiday", ExportColumn.TARGET to "900.00", ExportColumn.STARTING_BALANCE to "0.00",
                ExportColumn.CURRENT_BALANCE to "30.00", ExportColumn.CURRENCY to "EUR", ExportColumn.IS_IN_TOTAL to "YES",
                ExportColumn.TARGET_DATE to "day ${time.at("2027-06-30T12:00")}", ExportColumn.IS_FINISHED to "NO"
            ),
            mapOf(
                ExportColumn.GOAL to "🚲 Bicycle", ExportColumn.TARGET to "50.00", ExportColumn.STARTING_BALANCE to "0.00",
                ExportColumn.CURRENT_BALANCE to "0.00", ExportColumn.CURRENCY to "USD", ExportColumn.IS_IN_TOTAL to "YES", ExportColumn.IS_FINISHED to "YES"
            )
        ).inOrder()
    }

    private val budgets = listOf(
        Budget("b1", "fuel", BigDecimal("60"), "USD", createdAt = time.at("2026-11-02"), period = BudgetPeriod.TWO_WEEKS, carriesOver = true),
        Budget("b2", Budget.ALL_SPENDING, BigDecimal("300"), "KWD", period = BudgetPeriod.WEEK)
    )

    @Test
    fun `budgets are told by their category and their period`() {
        assertThat(tables(data(budgets = budgets)).find(ExportTable.BUDGETS).read()).containsExactly(
            mapOf(
                ExportColumn.CATEGORY to "Car", ExportColumn.SUBCATEGORY to "Fuel", ExportColumn.LIMIT to "60.00", ExportColumn.CURRENCY to "USD",
                ExportColumn.PERIOD to "TWO_WEEKS", ExportColumn.COUNTED_FROM to "day ${time.at("2026-11-02")}", ExportColumn.CARRIES_OVER to "YES"
            ),
            mapOf(
                ExportColumn.CATEGORY to "ALL_SPENDING", ExportColumn.LIMIT to "300.000", ExportColumn.CURRENCY to "KWD", ExportColumn.PERIOD to "WEEK",
                ExportColumn.CARRIES_OVER to "NO"
            )
        ).inOrder()
    }

    private fun rule(id: String, from: String? = "cash", to: String? = null, start: String = "2026-11-28T09:00", end: String? = null, index: Int = 1) =
        RecurringTransaction(
            id = id, amount = BigDecimal("12"), description = id, categoryId = if (from != null && to != null) SystemCategories.TRANSFER else "fuel",
            type = if (from == null) TransactionType.INCOME else if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER,
            fromWalletId = from, toWalletId = to, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at(start), nextIndex = index,
            endDate = end?.let(time::at), asksFirst = id == "bill", isPaused = id == "paused"
        )

    @Test
    fun `a recurring entry names the card it is going to be paid with`() {
        val phone = RecurringTransaction(
            id = "r", amount = BigDecimal("5"), type = TransactionType.EXPENSE, description = "Phone", categoryId = "expense_bills",
            fromWalletId = "w1", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 1L, debitCardId = "v"
        )
        val card = DebitCard("v", "w1", "Visa")
        fun table(vararg cards: DebitCard) =
            tables(data(recurring = listOf(phone, phone.copy(debitCardId = null)), debitCards = cards.toList())).find(ExportTable.RECURRING)
        assertThat(table(card).column(ExportColumn.DEBIT_CARD)).containsExactly("Visa", null).inOrder()
        for (gone in listOf(emptyArray(), arrayOf(card.copy(isDeleted = true)), arrayOf(card.copy(isActive = false)))) {
            assertThat(table(*gone).columns).doesNotContain(ExportColumn.DEBIT_CARD)
        }
    }

    @Test
    fun `recurring entries have an amount with a sign and their dates`() {
        val rules = listOf(rule("bill"), rule("pay", from = null, to = "bank"), rule("paused", to = "holiday"), rule("over", end = "2026-12-01"))
        val table = tables(data(recurring = rules)).find(ExportTable.RECURRING)
        assertThat(table.read().first()).containsExactly(
            ExportColumn.DESCRIPTION, "bill", ExportColumn.TYPE, "EXPENSE", ExportColumn.WALLET, "Cash", ExportColumn.AMOUNT, "-12.00",
            ExportColumn.CURRENCY, "USD", ExportColumn.CATEGORY, "Car", ExportColumn.SUBCATEGORY, "Fuel", ExportColumn.REPEATS, "EVERY_MONTH",
            ExportColumn.FIRST_DATE, "day ${time.at("2026-11-28T09:00")}", ExportColumn.NEXT_DATE, "day ${time.at("2026-12-28T09:00")}",
            ExportColumn.ASKS_FIRST, "YES", ExportColumn.IS_PAUSED, "NO"
        )
        assertThat(table.column(ExportColumn.AMOUNT)).containsExactly("-12.00", "12.000", "-12.00", "-12.00").inOrder()
        assertThat(table.column(ExportColumn.OTHER_WALLET)).containsExactly(null, null, "🏖️ Holiday", null).inOrder()
        assertThat(table.column(ExportColumn.IS_PAUSED)).containsExactly("NO", "NO", "YES", "NO").inOrder()
        // Nothing comes after the last day
        assertThat(table.column(ExportColumn.NEXT_DATE).last()).isNull()
    }

    private fun debt(id: String, day: String, direction: DebtDirection, transactionId: String?, vararg payments: Pair<String, String?>) =
        PersonDebtWithPayments(
            PersonDebt(
                id, "Person $id", direction, BigDecimal("50"), "EUR", description = "For $id", date = time.at(day),
                dueDate = time.at("2027-01-31").takeIf { id == "d1" }, transactionId = transactionId
            ),
            payments.mapIndexed { index, (amount, transaction) ->
                DebtPayment("$id$index", id, BigDecimal(amount), time.at("2026-12-0${index + 1}"), transaction)
            }
        )

    private val debts = listOf(
        debt("d2", "2026-11-20", DebtDirection.BORROWED, null, "50" to null),
        debt("d1", "2026-11-10", DebtDirection.LENT, "x1", "20" to "x2", "5.5" to null)
    )
    private val walletsOfDebts = mapOf("x1" to "cash", "x2" to "gone")

    @Test
    fun `debts say what is still open, and their payments have a table of their own`() {
        val tables = tables(data(debts = debts, walletOfTransaction = walletsOfDebts))
        assertThat(tables.find(ExportTable.DEBTS).read()).containsExactly(
            mapOf(
                ExportColumn.PERSON to "Person d1", ExportColumn.TYPE to "I_LENT", ExportColumn.DATE to "day ${time.at("2026-11-10")}",
                ExportColumn.AMOUNT to "50.00", ExportColumn.PAID_BACK to "25.50", ExportColumn.STILL_OPEN to "24.50", ExportColumn.CURRENCY to "EUR",
                ExportColumn.DUE_DATE to "day ${time.at("2027-01-31")}", ExportColumn.DESCRIPTION to "For d1", ExportColumn.WALLET to "Cash"
            ),
            mapOf(
                ExportColumn.PERSON to "Person d2", ExportColumn.TYPE to "I_BORROWED", ExportColumn.DATE to "day ${time.at("2026-11-20")}",
                ExportColumn.AMOUNT to "50.00", ExportColumn.PAID_BACK to "50.00", ExportColumn.STILL_OPEN to "0.00", ExportColumn.CURRENCY to "EUR",
                ExportColumn.DESCRIPTION to "For d2"
            )
        ).inOrder()
        val payments = tables.find(ExportTable.DEBT_PAYMENTS)
        assertThat(payments.column(ExportColumn.PERSON)).containsExactly("Person d1", "Person d2", "Person d1").inOrder()
        assertThat(payments.column(ExportColumn.AMOUNT)).containsExactly("20.00", "50.00", "5.50").inOrder()
        assertThat(payments.column(ExportColumn.WALLET)).containsExactly("Old account", null, null).inOrder()
    }

    @Test
    fun `categories stand below the one they belong to, without deleted ones and those of the app itself`() {
        val table = tables(data()).find(ExportTable.CATEGORIES)
        assertThat(table.read().map { listOf(it[ExportColumn.CATEGORY], it[ExportColumn.SUBCATEGORY], it[ExportColumn.TYPE]) }).containsExactly(
            listOf("Car", null, "EXPENSE"), listOf("Car", "Fuel", "EXPENSE"), listOf("Rent", null, "EXPENSE"), listOf("Salary", null, "INCOME")
        ).inOrder()
        assertThat(table.read().first()).containsAtLeast(ExportColumn.ICON, "🍞", ExportColumn.COLOR, "#112233")
    }

    @Test
    fun `currencies have their rates, and where one is from the internet, its date`() {
        val table = tables(data()).find(ExportTable.CURRENCIES)
        assertThat(table.column(ExportColumn.CODE)).containsExactly("USD", "EUR", "KWD", "PTS").inOrder()
        assertThat(table.column(ExportColumn.RATE)).containsExactly("1", "0.92", "0.307", null).inOrder()
        assertThat(table.column(ExportColumn.IS_DEFAULT)).containsExactly("YES", "NO", "NO", "NO").inOrder()
        assertThat(table.column(ExportColumn.RATE_DATE)).containsExactly(null, "day ${time.at("2026-12-20T08:00")}", null, null).inOrder()
        assertThat(table.column(ExportColumn.DECIMALS)).containsExactly("2", "2", "3", "0").inOrder()
    }

    @Test
    fun `second rates have columns of their own, once there are any`() {
        val one = tables(data()).find(ExportTable.CURRENCIES)
        assertThat(one.columns).doesNotContain(ExportColumn.SECOND_RATE)

        val table = tables(
            data(currencies = currencies.map { if (it.code == "EUR") it.copy(secondRate = BigDecimal("0.85"), usesSecondRate = true) else it })
        ).find(ExportTable.CURRENCIES)
        assertThat(table.column(ExportColumn.RATE)).containsExactly("1", "0.92", "0.307", null).inOrder()
        assertThat(table.column(ExportColumn.SECOND_RATE)).containsExactly(null, "0.85", null, null).inOrder()
        assertThat(table.column(ExportColumn.USES_SECOND_RATE)).containsExactly(null, "YES", null, null).inOrder()
    }

    @Test
    fun `a choice of wallets holds only what they have to do with`() {
        val everything = data(budgets, listOf(rule("bill"), rule("pay", from = null, to = "bank"), rule("aside", to = "holiday")), debts, walletsOfDebts)
        fun tables(vararg ids: String) = ExportTables(everything, ExportChoice(walletIds = ids.toSet()), PlainWords)

        val goal = tables("holiday")
        assertThat(goal.rowsOf(history).map { it.plain()[goal.transactions.columns.indexOf(ExportColumn.DESCRIPTION)] }).containsExactly("t3")
        assertThat(goal.chosenNames).containsExactly("🏖️ Holiday")
        assertThat(goal.others().map { it.table }).doesNotContain(ExportTable.BUDGETS)
        assertThat(goal.find(ExportTable.WALLETS).rows).isEmpty()
        assertThat(goal.find(ExportTable.GOALS).rows).hasSize(1)
        assertThat(goal.find(ExportTable.RECURRING).column(ExportColumn.DESCRIPTION)).containsExactly("aside")
        assertThat(goal.find(ExportTable.DEBTS).rows).isEmpty()
        assertThat(goal.find(ExportTable.DEBT_PAYMENTS).rows).isEmpty()
        assertThat(goal.find(ExportTable.CATEGORIES).rows).isEmpty()
        // The dollars came from another wallet, and dinars and points have nothing to do with it
        assertThat(goal.find(ExportTable.CURRENCIES).column(ExportColumn.CODE)).containsExactly("USD", "EUR").inOrder()

        val money = tables("cash", "gone").also { it.rowsOf(history) }
        assertThat(money.find(ExportTable.WALLETS).column(ExportColumn.WALLET)).containsExactly("Cash")
        assertThat(money.find(ExportTable.WALLETS).column(ExportColumn.STARTING_BALANCE)).containsExactly("100.00")
        assertThat(money.find(ExportTable.DEBTS).column(ExportColumn.PERSON)).containsExactly("Person d1")
        assertThat(money.find(ExportTable.DEBT_PAYMENTS).rows).hasSize(2)
        assertThat(money.find(ExportTable.CURRENCIES).column(ExportColumn.CODE)).containsExactly("USD", "EUR").inOrder()
        // Rent and a salary were booked there, and the bill for fuel is still to come
        assertThat(money.find(ExportTable.CATEGORIES).column(ExportColumn.SUBCATEGORY)).containsExactly(null, "Fuel", null, null)

        val all = ExportTables(everything, ExportChoice(), PlainWords)
        assertThat(all.chosenNames).isEmpty()
        assertThat(all.others().map { it.table }).containsExactlyElementsIn(ExportTable.entries.filterNot { it.isOnlyForUsers } - ExportTable.TRANSACTIONS).inOrder()
    }

    @Test
    fun `photos get their names where their entries stand`() {
        fun photo(id: String, recordId: String) = Attachment(id, recordId, "$id.photo", "key", "sum", 1L, createdAt = 1L)
        val photos = listOf(photo("1", "t2"), photo("2", "d1"), photo("3", "t5"))
        val data = data(debts = debts, walletOfTransaction = walletsOfDebts, photos = photos)
        val with = tables(data, ExportChoice(period = november, withPhotos = true), history.drop(1))
        assertThat(with.find(ExportTable.DEBTS).column(ExportColumn.PHOTOS)).containsExactly("2026-11-10 Person d1 For d1.jpg", null).inOrder()
        // The third belongs to a transaction that is not in the file
        assertThat(with.photoNames!!.named.mapValues { it.value.id })
            .containsExactly("2026-11-01 t2.jpg", "1", "2026-11-10 Person d1 For d1.jpg", "2")

        val without = tables(data)
        assertThat(without.photoNames).isNull()
        assertThat(without.find(ExportTable.DEBTS).columns).doesNotContain(ExportColumn.PHOTOS)
    }
}

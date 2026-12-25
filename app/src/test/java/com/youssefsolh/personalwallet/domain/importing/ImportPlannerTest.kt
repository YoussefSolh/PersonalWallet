package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.NOW
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.finder
import com.youssefsolh.personalwallet.domain.importing.ImportSamples.utc
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class ImportPlannerTest {

    private val dollar = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val euro = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8"))

    private fun wallet(id: String, name: String, balance: String = "100.00", currency: String = "USD", kind: WalletKind = WalletKind.NORMAL) =
        Wallet(id = id, name = name, balance = BigDecimal(balance), openingBalance = BigDecimal(balance), currency = currency, kind = kind)

    private fun surroundings(
        vararg wallets: Wallet,
        categories: List<Category> = emptyList(),
        saved: List<SavedEntry> = emptyList(),
        currencies: List<Currency> = listOf(dollar, euro)
    ) = ImportSurroundings(wallets.toList(), DefaultCategories.getDefaultCategories() + categories, currencies, saved)

    private fun saved(id: String, day: String, amount: String, description: String = "", from: String? = "w", to: String? = null, arrived: String? = null) =
        SavedEntry(
            id = id,
            time = DateReader(DateOrder.DAY_FIRST, NOW, utc).read(day)!!.millis + 3_600_000,
            type = if (from != null && to != null) TransactionType.TRANSFER else if (to != null) TransactionType.INCOME else TransactionType.EXPENSE,
            amount = BigDecimal(amount),
            destinationAmount = arrived?.let { BigDecimal(it) },
            fromWalletId = from,
            toWalletId = to,
            description = description
        )

    private fun planner(text: String, app: ImportSurroundings = surroundings(), fileName: String = "statement.csv"): ImportPlanner {
        val table = CsvTable.read(text.trimIndent())
        val reading = finder(table).find()
        return ImportPlanner(ImportSamples.read(table, reading), reading, app, ImportSamples.builtInNames, fileName, NOW, utc, Locale.US)
    }

    private fun ImportPlan.wallet(name: String) = wallets.single { it.file.name == name }
    private fun ImportPlan.category(name: String, isIncome: Boolean = false) =
        categories.single { it.use.category?.name == name && it.use.isIncome == isIncome }

    private val list = """
        Date,Wallet,Amount,Currency,Category,Description
        01/03/2026,Cash,-10,USD,Food,Bread
        02/03/2026,Cash,-5,USD,Taxi,Station
        03/03/2026,Bank,1000,USD,Salary,
        25/03/2026,Bank,-20.50,EUR,Food,Paris
    """

    @Test
    fun `wallets the user has are found by name and currency, the others are created`() {
        val plan = planner(list, surroundings(wallet("w", "cash "), wallet("s", "Bank", kind = WalletKind.SAVINGS))).plan(ImportChoices())
        assertThat(plan.wallet("Cash").wallet?.id).isEqualTo("w")
        assertThat(plan.wallet("Cash").choice).isEqualTo(WalletChoice.Existing("w", keepsBalance = true))
        // The name goes to one of the two currencies. A savings goal of the same name is no match
        assertThat(plan.wallets.map { it.file.currency to it.choice }).containsExactly(
            "USD" to WalletChoice.Existing("w", keepsBalance = true),
            "USD" to WalletChoice.Create("Bank"),
            "EUR" to WalletChoice.Create("Bank (EUR)")
        ).inOrder()
        assertThat(plan.wallets.map { it.balance?.toPlainString() }).containsExactly("100.00", "1000", "-20.50").inOrder()
        assertThat(plan.isReady).isTrue()
        assertThat(plan.newCurrencies).isEmpty()
        assertThat(listOf(plan.incomeCount, plan.expenseCount, plan.transferCount, plan.balanceCount)).containsExactly(1, 3, 0, 0).inOrder()
    }

    @Test
    fun `a balance of today decides what a new wallet starts with, and adding changes an existing one`() {
        val planner = planner(list, surroundings(wallet("w", "Cash")))
        val bank = FileWallet("Bank", "USD")
        val cash = FileWallet("Cash", "USD")
        val plan = planner.plan(
            ImportChoices(wallets = mapOf(bank to WalletChoice.Create("Main account", BigDecimal("1250")), cash to WalletChoice.Existing("w", keepsBalance = false)))
        )
        assertThat(plan.wallets.first { it.file == bank }.balance?.toPlainString()).isEqualTo("1250")
        assertThat(ImportPlanner.openingOf(plan.wallets.first { it.file == bank }.choice as WalletChoice.Create, BigDecimal("1000")).toPlainString()).isEqualTo("250")
        assertThat(plan.wallet("Cash").balance?.toPlainString()).isEqualTo("85.00")
    }

    @Test
    fun `leaving out a wallet leaves its transfers as changes of the other one`() {
        val text = """
            Date,Amount,From account,To account,Note
            15/01/2026,50,Bank,Cash,Out
            16/01/2026,20,Cash,Bank,Back
            17/01/2026,7,Cash,,Tea
        """
        val planner = planner(text)
        assertThat(planner.plan(ImportChoices()).transferCount).isEqualTo(2)
        val plan = planner.plan(ImportChoices(wallets = mapOf(FileWallet("Bank", "USD") to WalletChoice.LeaveOut)))
        assertThat(plan.entries.map { ImportSamples.line(it) }).containsExactly(
            "2026-01-15 BALANCE_UP 50 USD Cash | Out", "2026-01-16 BALANCE_DOWN 20 USD Cash | Back", "2026-01-17 EXPENSE 7 USD Cash | Tea"
        ).inOrder()
        val nothing = planner.plan(ImportChoices(wallets = mapOf(FileWallet("Cash", "USD") to WalletChoice.LeaveOut, FileWallet("Bank", "USD") to WalletChoice.LeaveOut)))
        assertThat(nothing.entries).isEmpty()
        assertThat(nothing.leftOutCount).isEqualTo(3)
        assertThat(nothing.isReady).isFalse()
        // Both in one wallet: nothing has moved
        val same = planner(text, surroundings(wallet("w", "All"))).plan(
            ImportChoices(wallets = mapOf(FileWallet("Cash", "USD") to WalletChoice.Existing("w"), FileWallet("Bank", "USD") to WalletChoice.Existing("w")))
        )
        assertThat(same.entries.map { it.kind }).containsExactly(EntryKind.EXPENSE)
    }

    @Test
    fun `without the name of a wallet the user is asked, if they have one that fits`() {
        val text = "Date,Description,Amount\n15/01/2026,Tea,-5\n16/01/2026,Pay,100\n"
        val new = planner(text, fileName = "Main_account_20260131.csv").plan(ImportChoices())
        assertThat(new.wallets.single().choice).isEqualTo(WalletChoice.Create("Main account"))
        assertThat(new.isReady).isTrue()

        val planner = planner(text, surroundings(wallet("w", "Cash", currency = "EUR"), wallet("s", "Goal", kind = WalletKind.SAVINGS)))
        val asked = planner.plan(ImportChoices())
        assertThat(asked.wallets.single().choice).isNull()
        assertThat(asked.wallets.single().asNew).isEqualTo(WalletChoice.Create("statement"))
        // The file does not say that it is in dollars, so it may be about the wallet in euros
        assertThat(asked.wallets.single().candidates.map { it.id }).containsExactly("w")
        assertThat(asked.isReady).isFalse()
        assertThat(planner.plan(ImportChoices(wallets = mapOf(FileWallet("", "USD") to WalletChoice.Create(" ")))).isReady).isFalse()
        val chosen = planner.plan(ImportChoices(wallets = mapOf(FileWallet("", "USD") to WalletChoice.Existing("w", keepsBalance = false))))
        assertThat(chosen.isReady).isTrue()
        assertThat(chosen.wallets.single().balance?.toPlainString()).isEqualTo("195.00")
        assertThat(chosen.newCurrencies).isEmpty()
        // A choice that is no longer possible is none
        assertThat(planner.plan(ImportChoices(wallets = mapOf(FileWallet("", "USD") to WalletChoice.Existing("s")))).isReady).isFalse()
    }

    @Test
    fun `the balance in the file tells whether the entries lead on from the balance in the app`() {
        val text = """
            Date,Description,Amount,Balance
            15/01/2026,Tea,-5.00,95.00
            16/01/2026,Pay,100.00,195.00
        """
        fun plan(balance: String) = planner(text, surroundings(wallet("w", "Cash", balance)))
            .plan(ImportChoices(wallets = mapOf(FileWallet("", "USD") to WalletChoice.Existing("w")))).wallets.single()
        assertThat(plan("100.00").keepsBalance).isFalse()
        assertThat(plan("100.00").balance?.toPlainString()).isEqualTo("195.00")
        assertThat(plan("195.00").keepsBalance).isTrue()
        assertThat(plan("195.00").balance?.toPlainString()).isEqualTo("195.00")
        // Both answers have an amount to show, whichever is suggested
        for (balance in listOf("100.00", "195.00")) {
            val wallet = plan(balance)
            assertThat(wallet.statedBalance?.toPlainString()).isEqualTo("195.00")
            assertThat(wallet.balanceIf(keeps = true)).isEqualTo(BigDecimal(balance))
            assertThat(wallet.balanceIf(keeps = false)).isEqualTo(BigDecimal(balance) + BigDecimal("95.00"))
        }
        // The first of the two is in the app already, and in its balance
        val later = planner(text, surroundings(wallet("w", "Cash", "95.00"), saved = listOf(saved("1", "15/01/2026", "5.00", "Tea"))))
            .plan(ImportChoices(wallets = mapOf(FileWallet("", "USD") to WalletChoice.Existing("w")))).wallets.single()
        assertThat(later.keepsBalance).isFalse()
        assertThat(later.balance?.toPlainString()).isEqualTo("195.00")
        // A new wallet starts so that it ends with what the bank says
        assertThat(planner(text).plan(ImportChoices()).wallets.single().choice).isEqualTo(WalletChoice.Create("statement", BigDecimal("195.00")))
    }

    @Test
    fun `categories are known, refunds are no income from groceries, and new ones go below their parents`() {
        val text = """
            Date,Amount,Category,Subcategory
            01/03/2026,-10,Food,
            02/03/2026,-12,Food,
            03/03/2026,4,Food,
            04/03/2026,-5,Transport,Bus
            05/03/2026,-5,Hobby,Paint
            06/03/2026,-6,Hobby,Paint
            07/03/2026,-7,Hobby,Other
            08/03/2026,-7,Food,Other
            09/03/2026,-8,,
            10/03/2026,9,,
        """
        val plan = planner(text).plan(ImportChoices())
        assertThat(plan.category("Food").category?.id).isEqualTo("expense_food")
        assertThat(plan.category("Food", isIncome = true).category?.id).isEqualTo("income_refund")
        assertThat(plan.category("Bus").isNew).isTrue()
        assertThat(plan.category("Transport").category?.id).isEqualTo("expense_transport")
        assertThat(plan.category("Transport").count).isEqualTo(0)
        assertThat(plan.category("Hobby").isNew).isTrue()
        assertThat(plan.categories.single { it.use.category == FileCategory("Other", "Food") }.category?.id).isEqualTo("expense_food")
        assertThat(plan.categories.single { it.use.category == FileCategory("Other", "Hobby") }.isNew).isTrue()
        assertThat(plan.categories.filter { it.use.category == null }.map { it.category?.id }).containsExactly("expense_other", "income_other").inOrder()
        // Spending first, main categories by the number of their entries, each followed by those below it
        assertThat(plan.categories.map { listOfNotNull(it.use.category?.parent, it.use.category?.name).joinToString(">") }).containsExactly(
            "Food", "Food>Other", "Hobby", "Hobby>Paint", "Hobby>Other", "Transport", "Transport>Bus", "", "Food", ""
        ).inOrder()
    }

    @Test
    fun `a category can be another one, new, or left out`() {
        val planner = planner(list)
        val taxi = CategoryUse(FileCategory("Taxi"), isIncome = false)
        assertThat(planner.plan(ImportChoices()).category("Taxi").isNew).isTrue()
        val chosen = planner.plan(ImportChoices(categories = mapOf(taxi to CategoryChoice.Existing("expense_transport"))))
        assertThat(chosen.category("Taxi").category?.id).isEqualTo("expense_transport")
        val without = planner.plan(ImportChoices(categories = mapOf(taxi to CategoryChoice.LeaveOut)))
        assertThat(without.entries).hasSize(3)
        assertThat(without.leftOutCount).isEqualTo(1)
        // It is still there to be taken back
        assertThat(without.category("Taxi").count).isEqualTo(1)
        // Income can't go into a category for spending
        assertThat(planner.plan(ImportChoices(categories = mapOf(taxi to CategoryChoice.Existing("income_salary")))).category("Taxi").isNew).isTrue()
    }

    @Test
    fun `what the app has already is left out, entry by entry`() {
        val text = """
            Date,Wallet,Amount,Description
            01/03/2026,Cash,-3,Coffee
            01/03/2026,Cash,-3,coffee
            01/03/2026,Cash,-3,Tea
            02/03/2026,Cash,-3,Coffee
            01/03/2026,Bank,-3,Coffee
            03/03/2026,Cash,7,Found
        """
        val app = surroundings(
            wallet("w", "Cash"),
            saved = listOf(saved("1", "01/03/2026", "3.00", "Coffee"), saved("2", "03/03/2026", "7", "Found", from = null, to = "w"), saved("3", "02/03/2026", "4", "Coffee"))
        )
        val planner = planner(text, app)
        val plan = planner.plan(ImportChoices())
        assertThat(plan.duplicates.map { it.line }).containsExactly(2, 7).inOrder()
        assertThat(plan.entries).hasSize(4)
        val all = planner.plan(ImportChoices(withDuplicates = true))
        assertThat(all.duplicates).hasSize(2)
        assertThat(all.entries).hasSize(6)
    }

    @Test
    fun `a transfer is known only if both its wallets know it`() {
        val text = "Date,Amount,From account,To account\n15/01/2026,50,Bank,Cash\n16/01/2026,20,Cash,Bank\n"
        val both = arrayOf(wallet("w", "Cash"), wallet("b", "Bank"))
        val transfer = saved("1", "15/01/2026", "50", from = "b", to = "w")
        assertThat(planner(text, surroundings(*both, saved = listOf(transfer))).plan(ImportChoices()).duplicates.map { it.line }).containsExactly(2)
        val half = saved("1", "15/01/2026", "50", from = "b")
        assertThat(planner(text, surroundings(*both, saved = listOf(half))).plan(ImportChoices()).duplicates).isEmpty()
        // A wallet that is only being created can't know anything
        assertThat(planner(text, surroundings(wallet("b", "Bank"), saved = listOf(half))).plan(ImportChoices()).duplicates.map { it.line }).containsExactly(2)
    }

    @Test
    fun `entries of an export of this app are known by their ids`() {
        val text = """
            Date,Time,Type,Amount,Currency,Category,Category Color,Description,Wallet,Transaction ID
            2026-03-15,10:30:05,EXPENSE,-50.00,USD,Food & Dining,#FF5722,Lunch,Cash,known
            2026-03-16,10:30:05,EXPENSE,-50.00,USD,Food & Dining,#FF5722,Lunch,Cash,new
        """
        // Changed since the export
        val app = surroundings(wallet("w", "Cash"), saved = listOf(saved("known", "15/03/2026", "55", "Late lunch")))
        assertThat(planner(text, app).plan(ImportChoices()).duplicates.map { it.id }).containsExactly("known")
    }

    @Test
    fun `entries still to come are left out unless the user wants them, and do not count for today`() {
        val text = "Date,Wallet,Amount\n30/12/2026,Bank,-10\n31/12/2026,Bank,-1\n01/01/2027,Bank,-100\n"
        val planner = planner(text, surroundings(wallet("w", "Cash")))
        val plan = planner.plan(ImportChoices())
        assertThat(plan.future).hasSize(1)
        assertThat(plan.wallets.single().balance?.toPlainString()).isEqualTo("-11")
        val bank = FileWallet("Bank", "USD")
        val today = BigDecimal("500")
        fun balance(choice: WalletChoice) =
            planner.plan(ImportChoices(wallets = mapOf(bank to choice), withFuture = true)).wallets.single().balance?.toPlainString()
        assertThat(balance(WalletChoice.Create("Bank", today))).isEqualTo("400")
        assertThat(balance(WalletChoice.Create("Bank"))).isEqualTo("-111")
        assertThat(balance(WalletChoice.Existing("w", keepsBalance = true))).isEqualTo("0.00")
        assertThat(balance(WalletChoice.Existing("w", keepsBalance = false))).isEqualTo("-11.00")
    }

    @Test
    fun `an unknown currency is added without a rate, the most used one first`() {
        val plan = planner(
            "Date,Wallet,Amount,Currency\n01/03/2026,Game,-10,GEM\n01/03/2026,Trip,-10,JPY\n02/03/2026,Trip,-10,JPY\n"
        ).plan(ImportChoices())
        assertThat(plan.newCurrencies.map { it.code }).containsExactly("JPY", "GEM").inOrder()
        val yen = plan.newCurrencies.first()
        assertThat(yen.name).isEqualTo("Japanese Yen")
        assertThat(yen.decimals).isEqualTo(0)
        assertThat(yen.exchangeRateToDefault.signum()).isEqualTo(0)
        assertThat(yen.isManualRate).isFalse()
        assertThat(plan.newCurrencies.last().symbol).isEqualTo("GEM")
    }

    @Test
    fun `where the file does not say what arrived in another currency, the app converts or lets it be`() {
        val text = "Date,Amount,From account,To account\n15/01/2026,50,Bank,Cash\n16/01/2026,20,Cash,Bank\n"
        fun kinds(currencies: List<Currency>) = planner(text, surroundings(wallet("b", "Bank"), wallet("w", "Cash", currency = "EUR"), currencies = currencies))
            .plan(ImportChoices()).entries.map { ImportSamples.line(it).substringAfter(' ') }
        assertThat(kinds(listOf(dollar, euro))).containsExactly("TRANSFER 50 USD Bank -> Cash 40.00 USD", "TRANSFER 20 USD Cash -> Bank 25.00 USD").inOrder()
        assertThat(kinds(listOf(dollar, euro.copy(exchangeRateToDefault = BigDecimal.ZERO))))
            .containsExactly("BALANCE_DOWN 50 USD Bank", "BALANCE_DOWN 20 USD Cash").inOrder()
    }

    @Test(timeout = 20_000)
    fun `a column with something else in it is noticed at once`() {
        val rows = (1..20_000).joinToString("\n") { "01/03/2026,-1,Account $it,Thing $it" }
        val table = CsvTable.read("Date,Amount,First,Second\n$rows")
        val finder = finder(table)
        fun failure(field: ImportField, column: Int): ImportFailure {
            val reading = finder.withColumns(finder.find(), mapOf(ImportField.DATE to 0, ImportField.AMOUNT to 1, field to column))
            val content = ImportSamples.read(table, reading)
            return assertThrows(ImportException::class.java) {
                ImportPlanner(content, reading, surroundings(), ImportSamples.builtInNames, "x.csv", NOW, utc)
            }.failure
        }
        assertThat(failure(ImportField.WALLET, 2)).isEqualTo(ImportFailure.TOO_MANY_WALLETS)
        assertThat(failure(ImportField.CATEGORY, 3)).isEqualTo(ImportFailure.TOO_MANY_CATEGORIES)
    }

    @Test
    fun `names of files`() {
        assertThat(NameFromFile.of("Savings-20260315-103000.csv")).isEqualTo("Savings")
        assertThat(NameFromFile.of("Main account (2).CSV")).isEqualTo("Main account")
        assertThat(NameFromFile.of("my_card.txt")).isEqualTo("my card")
        assertThat(NameFromFile.of("20260315.csv")).isEqualTo("20260315")
        assertThat(NameFromFile.of("")).isEmpty()
        assertThat(NameFromFile.of(".csv")).isEmpty()
    }

    private val ownHeader = "Date,Time,Type,Wallet,Amount,Currency,Category,Subcategory,Description,Other wallet,Amount in other wallet," +
        "Currency of other wallet,Note on the part,Transaction code"

    @Test
    fun `a split transaction counts for each category, and loses the parts nobody wants`() {
        val planner = planner(
            """
            $ownHeader
            2026-03-01,10:00:00,Expense,Cash,-40.00,USD,Food,,Market,,,,,a
            2026-03-01,10:00:00,Expense,Cash,-15.00,USD,Soap,,Market,,,,Green,a
            2026-03-02,10:00:00,Expense,Cash,-2.00,USD,Soap,,,,,,,b
            """
        )
        val plan = planner.plan(ImportChoices())
        assertThat(plan.entries.map { it.amount.toPlainString() }).containsExactly("55.00", "2.00").inOrder()
        assertThat(plan.category("Soap").count).isEqualTo(2)
        assertThat(plan.category("Food").count).isEqualTo(1)

        val withoutFood = planner.plan(ImportChoices(categories = mapOf(plan.category("Food").use to CategoryChoice.LeaveOut)))
        val soap = withoutFood.entries.first()
        assertThat(listOf(soap.amount.toPlainString(), soap.category?.name, soap.description)).containsExactly("15.00", "Soap", "Market – Green").inOrder()
        assertThat(soap.parts).isEmpty()
        assertThat(withoutFood.leftOutCount).isEqualTo(0)
        assertThat(withoutFood.wallet("Cash").change.toPlainString()).isEqualTo("-17.00")

        val withoutSoap = planner.plan(ImportChoices(categories = mapOf(plan.category("Soap").use to CategoryChoice.LeaveOut)))
        assertThat(withoutSoap.entries.map { it.amount.toPlainString() }).containsExactly("40.00")
        assertThat(withoutSoap.leftOutCount).isEqualTo(1)
    }

    /** That table has no codes, so each part stands there as a transaction of its own. */
    @Test
    fun `the parts in the short table of a wallet are known when the app has the transaction`() {
        val market = SavedEntry(
            id = "a", time = saved("a", "01/03/2026", "55.00").time, type = TransactionType.EXPENSE, amount = BigDecimal("55.00"),
            destinationAmount = null, fromWalletId = "w", toWalletId = null, description = "Market",
            parts = listOf(TransactionPart("food", BigDecimal("40.00")), TransactionPart("soap", BigDecimal("15.00"), "Green"))
        )
        val plan = planner(
            """
            Date,Type,Wallet,Amount,Currency,Category,Subcategory,Description
            2026-03-01,Expense,Cash,-40.00,USD,Food,,Market
            2026-03-01,Expense,Cash,-15.00,USD,Soap,,Market – Green
            2026-03-01,Expense,Cash,-15.00,USD,Soap,,Market – Green
            """,
            surroundings(wallet("w", "Cash"), saved = listOf(market))
        ).plan(ImportChoices())
        assertThat(plan.duplicates).hasSize(2)
        assertThat(plan.entries).hasSize(1)
    }
}

package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetPeriod
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.shares
import com.youssefsolh.personalwallet.domain.util.CategoryArrangement
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.earnsInterest
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isFinishedGoal
import com.youssefsolh.personalwallet.domain.util.isGoal
import java.math.BigDecimal

/** What the app has, without the transactions: there can be too many of those to hold them all. */
class ExportData(
    /** In the order they were made, with the ones the user has deleted: the history still names them. */
    val wallets: List<Wallet>,
    /** With deleted ones, for the same reason. */
    val categories: List<Category>,
    val currencies: List<Currency>,
    val budgets: List<Budget> = emptyList(),
    val recurring: List<RecurringTransaction> = emptyList(),
    val debts: List<PersonDebtWithPayments> = emptyList(),
    /** Which wallet the money of a debt or a payment went through, by the id of the transaction. */
    val walletOfTransaction: Map<String, String> = emptyMap(),
    /** Empty when they are not to come along. */
    val photos: List<Attachment> = emptyList(),
    /** With deleted ones, too. */
    val debitCards: List<DebitCard> = emptyList()
)

/** A table with all its rows. */
class FilledTable(val table: ExportTable, val columns: List<ExportColumn>, val rows: List<List<ExportCell>>)

/** Makes the rows of all tables out of [data]. The transactions are handed over one after the other. */
class ExportTables(private val data: ExportData, private val choice: ExportChoice, private val words: ExportWords) {

    private val decimals = DecimalsOf(data.currencies)
    private val walletNames = WalletNames(data.wallets, words.of(ExportWord.DELETED_WALLET))
    private val categoryNames = CategoryNames(data.categories, words)
    private val wallets = data.wallets.filter { !it.isDeleted && (choice.walletIds == null || it.id in choice.walletIds) }
    private val walletIds = wallets.mapTo(HashSet()) { it.id }
    private val currencyOf = data.wallets.associate { it.id to it.currency }

    /** What the transactions of the period changed in each wallet, and those after it. */
    private val changes = HashMap<String, BigDecimal>()
    private val laterChanges = HashMap<String, BigDecimal>()

    /** Only these belong into a file about some of the wallets. */
    private val usedCategories = HashSet<String>()
    private val usedCurrencies = HashSet<String>()

    /** Null when the photos do not come along. */
    val photoNames: PhotoNames? = if (choice.withPhotos) PhotoNames(data.photos) else null

    /** With the id: it tells which rows are parts of one transaction. */
    val transactions = TransactionTable(
        data.wallets, decimals, walletNames, categoryNames, words, TransactionTable.EVERYTHING + ExportColumn.ID, photoNames,
        data.debitCards
    )

    /** The names of the wallets the file is about. */
    val chosenNames: List<String> get() = if (choice.isAboutEverything) emptyList() else wallets.map { walletNames.of(it.id) }

    /**
     * The rows for some of the transactions. The balances follow from what goes through here, so
     * all have to, from the beginning of the period to the last one there is, and each only once.
     */
    fun rowsOf(transactions: List<Transaction>): List<List<ExportCell>> {
        val (inPeriod, later) = transactions.partition { choice.period == null || it.timestamp <= choice.period.end }
        changes.addAll(inPeriod)
        laterChanges.addAll(later)
        return inPeriod.filter(::isInFile).flatMap { transaction ->
            transaction.shares.forEach { usedCategories.addAll(categoryNames.withMain(it.categoryId)) }
            usedCurrencies.addAll(listOf(transaction.fromWalletId, transaction.toWalletId).mapNotNull { currencyOf[it] } + transaction.defaultCurrency)
            this.transactions.rows(transaction, walletIds::contains)
        }
    }

    private fun MutableMap<String, BigDecimal>.addAll(transactions: List<Transaction>) =
        transactions.changesByWallet().forEach { (walletId, change) -> this[walletId] = (this[walletId] ?: BigDecimal.ZERO) + change }

    private fun isInFile(transaction: Transaction) =
        choice.isAboutEverything || transaction.fromWalletId in walletIds || transaction.toWalletId in walletIds

    /** Every other table, once all transactions have gone through [rowsOf]. */
    fun others(): List<FilledTable> = listOfNotNull(
        walletLayout.fill(ExportTable.WALLETS, wallets.filterNot { it.isGoal }),
        goalLayout.fill(ExportTable.GOALS, wallets.filter { it.isGoal }),
        if (choice.isAboutEverything) budgetLayout.fill(ExportTable.BUDGETS, data.budgets) else null,
        ruleLayout.fill(ExportTable.RECURRING, rules),
        debtLayout.fill(ExportTable.DEBTS, debts),
        paymentLayout.fill(ExportTable.DEBT_PAYMENTS, debts.flatMap { debt -> debt.payments.map { debt to it } }.sortedBy { it.second.date }),
        categoryLayout.fill(ExportTable.CATEGORIES, categories()),
        currencyLayout.fill(ExportTable.CURRENCIES, currencies())
    )

    private fun <T> TableLayout<T>.fill(table: ExportTable, items: List<T>) = FilledTable(table, columns, items.map(::row))

    private fun yesOrNo(isSo: Boolean) = textCell(words.of(if (isSo) ExportWord.YES else ExportWord.NO))

    private fun amount(amount: BigDecimal, currency: String) = ExportCell.Number(amount, decimals.of(currency))

    // Wallets and savings goals

    /**
     * The balance of today is known, and so is what changed since the period began. Counted back
     * from there, the tables always add up.
     */
    private fun balanceAfter(wallet: Wallet) = wallet.balance - (laterChanges[wallet.id] ?: BigDecimal.ZERO)
    private fun balanceBefore(wallet: Wallet) = balanceAfter(wallet) - (changes[wallet.id] ?: BigDecimal.ZERO)

    private fun TableLayout.Builder<Wallet>.balances() {
        if (choice.period == null) {
            column(ExportColumn.STARTING_BALANCE) { amount(balanceBefore(it), it.currency) }
        } else {
            column(ExportColumn.BALANCE_BEFORE) { amount(balanceBefore(it), it.currency) }
            column(ExportColumn.BALANCE_AFTER) { amount(balanceAfter(it), it.currency) }
        }
        column(ExportColumn.CURRENT_BALANCE) { amount(it.balance, it.currency) }
        column(ExportColumn.CURRENCY) { textCell(it.currency) }
        column(ExportColumn.IS_IN_TOTAL) { yesOrNo(it.isInTotal) }
    }

    private val walletLayout = TableLayout.of<Wallet> {
        column(ExportColumn.WALLET) { textCell(walletNames.of(it.id)) }
        balances()
        // What nobody has said needs no empty column
        if (wallets.any { it.typeOfAccount != null }) {
            column(ExportColumn.ACCOUNT_TYPE) { wallet -> textCell(wallet.typeOfAccount?.let(words::of).orEmpty()) }
        }
        if (wallets.any { !it.isEveryday }) column(ExportColumn.IS_EVERYDAY) { yesOrNo(it.isEveryday) }
        if (wallets.any { it.lowBalance != null }) {
            column(ExportColumn.LOW_BALANCE) { wallet -> wallet.lowBalance?.let { amount(it, wallet.currency) } ?: ExportCell.Empty }
        }
        if (wallets.any { it.earnsInterest }) {
            column(ExportColumn.INTEREST_RATE) { wallet ->
                wallet.interestRate?.takeIf { wallet.earnsInterest }?.let { ExportCell.Number(it) } ?: ExportCell.Empty
            }
        }
        if (wallets.any { it.isCard }) {
            fun day(wallet: Wallet, day: Int?) = if (day != null && wallet.isCard) ExportCell.Number(BigDecimal(day)) else ExportCell.Empty
            column(ExportColumn.CREDIT_LIMIT) { card ->
                card.creditLimit?.takeIf { card.isCard }?.let { amount(it, card.currency) } ?: ExportCell.Empty
            }
            column(ExportColumn.STATEMENT_DAY) { day(it, it.statementDay) }
            column(ExportColumn.CARD_DUE_DAY) { day(it, it.dueDay) }
        }
    }

    private val Wallet.typeOfAccount: ExportWord?
        get() = if (isCard) ExportWord.CREDIT_CARD else when (accountType) {
            AccountType.CASH -> ExportWord.CASH
            AccountType.BANK -> ExportWord.BANK_ACCOUNT
            AccountType.SAVINGS_ACCOUNT -> ExportWord.SAVINGS_ACCOUNT
            AccountType.PREPAID_CARD -> ExportWord.PREPAID_CARD
            AccountType.E_WALLET -> ExportWord.E_WALLET
            AccountType.OTHER -> ExportWord.OTHER_ACCOUNT
            null -> null
        }

    private val goalLayout = TableLayout.of<Wallet> {
        column(ExportColumn.GOAL) { textCell(walletNames.of(it.id)) }
        column(ExportColumn.TARGET) { goal -> goal.goalAmount?.let { amount(it, goal.currency) } ?: ExportCell.Empty }
        balances()
        column(ExportColumn.TARGET_DATE) { dayCell(it.goalDate) }
        column(ExportColumn.IS_FINISHED) { yesOrNo(it.isFinishedGoal) }
    }

    // Planning

    private val budgetLayout = TableLayout.of<Budget> {
        column(ExportColumn.CATEGORY) {
            textCell(if (it.isForAllSpending) words.of(ExportWord.ALL_SPENDING) else categoryNames.main(it.categoryId))
        }
        column(ExportColumn.SUBCATEGORY) { textCell(if (it.isForAllSpending) "" else categoryNames.sub(it.categoryId)) }
        column(ExportColumn.LIMIT) { amount(it.amount, it.currency) }
        column(ExportColumn.CURRENCY) { textCell(it.currency) }
        column(ExportColumn.PERIOD) {
            textCell(
                words.of(
                    when (it.period) {
                        BudgetPeriod.MONTH -> ExportWord.MONTH
                        BudgetPeriod.WEEK -> ExportWord.WEEK
                        BudgetPeriod.TWO_WEEKS -> ExportWord.TWO_WEEKS
                    }
                )
            )
        }
        column(ExportColumn.COUNTED_FROM) { dayCell(if (it.period == BudgetPeriod.TWO_WEEKS) it.startDate ?: it.createdAt else null) }
        column(ExportColumn.CARRIES_OVER) { yesOrNo(it.carriesOver) }
    }

    private val rules = data.recurring.filter { choice.isAboutEverything || it.fromWalletId in walletIds || it.toWalletId in walletIds }

    private val ruleLayout = TableLayout.of<RecurringTransaction> {
        fun ownWallet(rule: RecurringTransaction) = if (rule.type == TransactionType.INCOME) rule.toWalletId else rule.fromWalletId
        fun currency(rule: RecurringTransaction) = currencyOf[ownWallet(rule)].orEmpty()
        column(ExportColumn.DESCRIPTION) { textCell(it.description) }
        column(ExportColumn.TYPE) { textCell(words.of(TransactionTable.kindOf(it.type, it.categoryId))) }
        column(ExportColumn.WALLET) { textCell(ownWallet(it)?.let(walletNames::of).orEmpty()) }
        column(ExportColumn.AMOUNT) {
            amount(if (it.type == TransactionType.INCOME) it.amount else it.amount.negate(), currency(it))
        }
        column(ExportColumn.CURRENCY) { textCell(currency(it)) }
        column(ExportColumn.CATEGORY) { textCell(categoryNames.main(it.categoryId)) }
        column(ExportColumn.SUBCATEGORY) { textCell(categoryNames.sub(it.categoryId)) }
        column(ExportColumn.OTHER_WALLET) { rule ->
            textCell(rule.toWalletId?.takeIf { rule.type == TransactionType.TRANSFER }?.let(walletNames::of).orEmpty())
        }
        column(ExportColumn.REPEATS) {
            textCell(
                words.of(
                    when (it.frequency) {
                        RecurrenceFrequency.DAILY -> ExportWord.EVERY_DAY
                        RecurrenceFrequency.WEEKLY -> ExportWord.EVERY_WEEK
                        RecurrenceFrequency.EVERY_TWO_WEEKS -> ExportWord.EVERY_TWO_WEEKS
                        RecurrenceFrequency.MONTHLY -> ExportWord.EVERY_MONTH
                        RecurrenceFrequency.YEARLY -> ExportWord.EVERY_YEAR
                    }
                )
            )
        }
        column(ExportColumn.FIRST_DATE) { dayCell(it.startDate) }
        column(ExportColumn.NEXT_DATE) { dayCell(if (it.hasEnded) null else it.nextDate) }
        column(ExportColumn.LAST_DAY) { dayCell(it.endDate) }
        column(ExportColumn.ASKS_FIRST) { yesOrNo(it.asksFirst) }
        column(ExportColumn.IS_PAUSED) { yesOrNo(it.isPaused) }
        if (rules.any { it.instalmentTotal != null }) {
            column(ExportColumn.PRICE_IN_ALL) { rule -> rule.instalmentTotal?.let { amount(it.negate(), currency(rule)) } ?: ExportCell.Empty }
        }
        // One that is deleted or switched off is not used for the next date either
        val cardNames = data.debitCards.filter { it.isUsable }.associate { it.id to it.name }
        if (rules.any { it.debitCardId in cardNames }) column(ExportColumn.DEBIT_CARD) { textCell(cardNames[it.debitCardId].orEmpty()) }
    }

    // Debts with people

    private fun walletOf(transactionId: String?): String? = transactionId?.let { data.walletOfTransaction[it] }

    private val debts = data.debts
        .filter { debt ->
            val transactions = debt.payments.map { it.transactionId } + debt.debt.transactionId
            choice.isAboutEverything || transactions.any { walletOf(it) in walletIds }
        }
        .sortedBy { it.debt.date }

    private fun directionOf(debt: PersonDebtWithPayments) =
        textCell(words.of(if (debt.debt.direction == DebtDirection.LENT) ExportWord.I_LENT else ExportWord.I_BORROWED))

    private val debtLayout = TableLayout.of<PersonDebtWithPayments> {
        column(ExportColumn.PERSON) { textCell(it.debt.person) }
        column(ExportColumn.TYPE, ::directionOf)
        column(ExportColumn.DATE) { dayCell(it.debt.date) }
        column(ExportColumn.AMOUNT) { amount(it.debt.amount, it.debt.currency) }
        column(ExportColumn.PAID_BACK) { amount(it.paid, it.debt.currency) }
        column(ExportColumn.STILL_OPEN) { amount(it.remaining, it.debt.currency) }
        column(ExportColumn.CURRENCY) { textCell(it.debt.currency) }
        column(ExportColumn.DUE_DATE) { dayCell(it.debt.dueDate) }
        column(ExportColumn.DESCRIPTION) { textCell(it.debt.description) }
        column(ExportColumn.WALLET) { textCell(walletOf(it.debt.transactionId)?.let(walletNames::of).orEmpty()) }
        if (photoNames != null) {
            column(ExportColumn.PHOTOS) { (debt, _) ->
                textCell(photoNames.of(debt.id, debt.date, debt.person + " " + debt.description).joinToString(", "))
            }
        }
    }

    private val paymentLayout = TableLayout.of<Pair<PersonDebtWithPayments, DebtPayment>> {
        column(ExportColumn.PERSON) { (debt, _) -> textCell(debt.debt.person) }
        column(ExportColumn.TYPE) { (debt, _) -> directionOf(debt) }
        column(ExportColumn.DATE) { (_, payment) -> dayCell(payment.date) }
        column(ExportColumn.AMOUNT) { (debt, payment) -> amount(payment.amount, debt.debt.currency) }
        column(ExportColumn.CURRENCY) { (debt, _) -> textCell(debt.debt.currency) }
        column(ExportColumn.DESCRIPTION) { (debt, _) -> textCell(debt.debt.description) }
        column(ExportColumn.WALLET) { (_, payment) -> textCell(walletOf(payment.transactionId)?.let(walletNames::of).orEmpty()) }
    }

    // Categories and currencies

    /** Those that can be chosen in the app, spending first, each followed by what belongs to it. */
    private fun categories(): List<Category> {
        rules.forEach { usedCategories.addAll(categoryNames.withMain(it.categoryId)) }
        val shown = data.categories.filter {
            !it.isDeleted && it.id !in SystemCategories.ids && (choice.isAboutEverything || it.id in usedCategories)
        }
        return listOf(TransactionType.EXPENSE, TransactionType.INCOME).flatMap { type ->
            CategoryArrangement(shown.filter { it.type == type }, { words.ofCategory(it.id, it.name) }, words.nameOrder).byName.flatMap { it.all }
        }
    }

    private val categoryLayout = TableLayout.of<Category> {
        column(ExportColumn.CATEGORY) { textCell(categoryNames.main(it.id)) }
        column(ExportColumn.SUBCATEGORY) { textCell(categoryNames.sub(it.id)) }
        column(ExportColumn.TYPE) { textCell(words.of(TransactionTable.kindOf(it.type, it.id))) }
        column(ExportColumn.ICON) { textCell(it.icon) }
        column(ExportColumn.COLOR) { textCell(it.color) }
    }

    private fun currencies(): List<Currency> {
        val used = usedCurrencies + wallets.map { it.currency } + debts.map { it.debt.currency }
        return data.currencies.filter { choice.isAboutEverything || it.isDefault || it.code in used }
    }

    private val currencyLayout = TableLayout.of<Currency> {
        column(ExportColumn.CODE) { textCell(it.code) }
        column(ExportColumn.NAME) { textCell(it.name) }
        column(ExportColumn.SYMBOL) { textCell(it.symbol) }
        column(ExportColumn.DECIMALS) { ExportCell.Number(BigDecimal(it.decimals)) }
        column(ExportColumn.IS_DEFAULT) { yesOrNo(it.isDefault) }
        column(ExportColumn.RATE) {
            if (it.firstRate.signum() > 0) ExportCell.Number(it.firstRate) else ExportCell.Empty
        }
        column(ExportColumn.RATE_DATE) { dayCell(it.onlineSince) }
        // Only in the file of somebody who has one
        if (data.currencies.any { it.hasSecondRate }) {
            column(ExportColumn.SECOND_RATE) { if (it.hasSecondRate) ExportCell.Number(it.secondRate!!) else ExportCell.Empty }
            column(ExportColumn.USES_SECOND_RATE) { if (it.hasSecondRate) yesOrNo(it.usesSecondRate) else ExportCell.Empty }
        }
    }
}

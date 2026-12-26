package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.importing.EntryKind
import com.youssefsolh.personalwallet.domain.importing.FileEntry
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.importing.RowProblem
import com.youssefsolh.personalwallet.domain.importing.UnreadableRow
import com.youssefsolh.personalwallet.domain.matching.BankLine
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.OwnEntry
import com.youssefsolh.personalwallet.domain.matching.Statement
import com.youssefsolh.personalwallet.domain.matching.StatementAnswers
import com.youssefsolh.personalwallet.domain.matching.StatementMatcher
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.matching.MatchResult
import com.youssefsolh.personalwallet.presentation.matching.MatchStep
import com.youssefsolh.personalwallet.presentation.matching.MatchUiState
import java.math.BigDecimal
import java.util.TimeZone

/** The everyday account next to a statement of the first half of March 2026. */
object MatchSamples {
    private val wallet = SampleData.wallets.first()
    private val others = SampleData.wallets.drop(1).filter { it.currency == wallet.currency }
    private val categories = DefaultCategories.getDefaultCategories()
    private val utc = TimeZone.getTimeZone("UTC")
    private val march = LocalDays.number(SampleData.NOW, utc) - 14

    private fun line(index: Int, day: Int, amount: String, text: String, isPending: Boolean = false) =
        BankLine(index, march + day - 1, BigDecimal(amount), text, isPending)

    private class Own(val id: String, val day: Int, val amount: String, val text: String, val category: String, val isConverted: Boolean = false)

    private fun statement(lines: List<BankLine>, own: List<Own>, stated: String?, atEnd: String, elsewhere: List<OwnEntry> = emptyList(), startDay: Long? = null): Statement {
        val rows = own.map(::row).associateBy { it.id }
        val entries = own.map { OwnEntry(it.id, march + it.day - 1, BigDecimal(it.amount), it.text, isConverted = it.isConverted) }
        val match = StatementMatcher(lines, entries, elsewhere = elsewhere, startDay = startDay).match()
        return Statement(
            wallet = wallet,
            entries = lines.associate { line ->
                line.index to FileEntry(
                    line = line.index + 2, time = LocalDays.start(line.day, utc), kind = if (line.change.signum() > 0) EntryKind.INCOME else EntryKind.EXPENSE,
                    amount = line.change.abs(), wallet = FileWallet("", "USD"), description = line.text
                )
            },
            match = match,
            rows = rows,
            suggestions = lines.associate { line ->
                line.index to LineTarget.Category(
                    when {
                        "BAKERY" in line.text -> "expense_coffee"
                        line.change.signum() > 0 -> "income_other"
                        else -> "expense_other"
                    }
                )
            },
            namedWallets = lines.filter { "SAVINGS" in it.text }.associate { it.index to others.first().id },
            elsewhere = elsewhere.associate { it.id to (others.last() to LocalDays.start(it.day, utc)) },
            transferWallets = others,
            categories = categories,
            firstDay = lines.minOf { it.day },
            lastDay = lines.maxOf { it.day },
            balanceAtEnd = BigDecimal(atEnd),
            statedBalance = stated?.let { BigDecimal(it) },
            seemsReversed = false,
            lastBookedDay = lines.filter { !it.isPending }.maxOf { it.day }
        )
    }

    private fun row(own: Own): ListedTransaction {
        val amount = BigDecimal(own.amount)
        val isIn = amount.signum() > 0
        val transaction = Transaction(
            id = own.id, amount = amount.abs(), type = if (isIn) TransactionType.INCOME else TransactionType.EXPENSE, description = own.text,
            categoryId = own.category, fromWalletId = wallet.id.takeUnless { isIn }, toWalletId = wallet.id.takeIf { isIn },
            timestamp = LocalDays.start(march + own.day - 1, utc) + LocalDays.DAY_MILLIS / 2
        )
        return ListedTransaction(
            TransactionWithCategory(transaction, categories.firstOrNull { it.id == own.category }, wallet.id, wallet.unit),
            fromWalletName = wallet.name.takeUnless { isIn }, toWalletName = wallet.name.takeIf { isIn }
        )
    }

    private val lines = listOf(
        line(0, 2, "3200.00", "ACME CORP PAYROLL 03/2026"),
        line(1, 3, "-84.30", "CARD 4711 GREEN GROCER LTD"),
        line(2, 5, "-1150.00", "STANDING ORDER HARBOUR HOMES"),
        line(3, 6, "-3.50", "CORNER CAFE"),
        line(4, 9, "-42.10", "CITY POWER AND WATER"),
        line(5, 11, "-7.80", "OLD MILL BAKERY"),
        line(6, 12, "-200.00", "ONLINE TRANSFER SAVINGS"),
        line(7, 13, "-40.00", "BOOKSHOP AT THE STATION"),
        line(8, 14, "-18.00", "FERRY TICKETS", isPending = true),
        line(9, 13, "91.37", "INCOMING FROM EUR ACCOUNT"),
        line(10, 1, "-9.99", "BEFORE")
    )
    private val own = listOf(
        Own("pay", 2, "3200.00", "Salary", "income_salary"),
        Own("food", 2, "-84.30", "Weekly shop", "expense_groceries"),
        Own("rent", 4, "-1150.00", "Rent", "expense_rent"),
        Own("coffee", 5, "-3.50", "Coffee", "expense_coffee"),
        Own("tea", 6, "-3.50", "Tea with Mona", "expense_coffee"),
        Own("power", 8, "-42.10", "", "expense_utilities"),
        Own("gym", 7, "-29.00", "Gym", "expense_fitness"),
        Own("shoes", 13, "-65.00", "Running shoes", "expense_shopping"),
        Own("exchange", 12, "92.00", "From the euro account", "income_other", isConverted = true)
    )

    /** A bit of everything. */
    private val everything = MatchResult(
        statement(
            lines, own, stated = "2100.00", atEnd = "2450.75", elsewhere = listOf(OwnEntry("book", march + 12, BigDecimal("-40.00"), "Book")), startDay = march + 1
        ),
        unreadable = listOf(UnreadableRow(14, RowProblem.BAD_DATE, "Closing balance · 2,100.00")), unreadableCount = 1
    )

    private fun shown(result: MatchResult) = MatchUiState(
        step = MatchStep.RESULT, wallet = wallet, fileName = "statement-2026-03.csv", currencies = listOf(SampleData.usd, SampleData.eur), result = result
    )

    val result = shown(everything)

    /** Every line was found, and the balance of the bank was typed in. */
    val allFound = shown(
        MatchResult(statement(lines.take(3), own.take(3), stated = null, atEnd = "2450.75"), answers = StatementAnswers(bank = "2450.75"))
    )

    /** What the bank doesn't have explains the difference. */
    val explained = shown(MatchResult(statement(lines.take(3) + lines[4], own.take(3) + own[5] + own[6], stated = "2479.75", atEnd = "2450.75")))

    val accounts = MatchUiState(
        step = MatchStep.ACCOUNT, wallet = wallet, fileName = "accounts.ofx", accounts = mapOf(FileWallet("7890", "USD") to 42, FileWallet("0001", "USD") to 3)
    )

    val start = MatchUiState(wallet = wallet)
}

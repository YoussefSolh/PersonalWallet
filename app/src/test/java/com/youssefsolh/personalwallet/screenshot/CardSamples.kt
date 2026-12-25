package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.domain.usecase.CardPurchase
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.CardChange
import com.youssefsolh.personalwallet.domain.util.RuleSchedule
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.cards.PayCardUiState
import com.youssefsolh.personalwallet.presentation.entry.PartInput
import com.youssefsolh.personalwallet.presentation.goals.GoalTransfer
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import java.math.BigDecimal
import java.time.LocalDate

/** A credit card on 15 March 2026. The numbers of its bills are worked out by the app. */
object CardSamples {

    private const val HOUR = 60L * 60 * 1000

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    private fun card(balance: String, limit: String? = "2000.00", statementDay: Int? = 5, dueDay: Int? = 20) = Wallet(
        id = "card", name = "Visa", balance = BigDecimal(balance), currency = "USD", currencySymbol = "$", kind = WalletKind.CARD,
        creditLimit = limit?.let(::BigDecimal), statementDay = statementDay, dueDay = dueDay, createdAt = day("2025-12-01") * 24 * HOUR
    )

    private fun overview(card: Wallet, vararg changes: Pair<String, String>, purchases: List<CardPurchase> = emptyList()) = CardOverview(
        card, CardBills.of(card, changes.map { (date, amount) -> CardChange(day(date), BigDecimal(amount)) }, day("2026-03-15")), purchases
    )

    private val laptop = RecurringTransaction(
        id = "laptop", amount = BigDecimal("83.33"), type = TransactionType.EXPENSE, description = "Laptop", categoryId = "expense_shopping",
        fromWalletId = "card", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = day("2026-01-10") * 24 * HOUR, nextIndex = 3,
        endDate = RuleSchedule(day("2026-01-10") * 24 * HOUR, RecurrenceFrequency.MONTHLY).lastOf(12), instalmentTotal = BigDecimal("1000.00")
    )
    private val shopping = Category("expense_shopping", "Shopping", "🛍️", "#8E24AA", TransactionType.EXPENSE)

    private val spentAndPaid = arrayOf("2026-02-20" to "-446.50", "2026-03-10" to "-165.80", "2026-03-12" to "200.00")
    val openChanges = spentAndPaid.map { (date, amount) -> CardChange(day(date), BigDecimal(amount)) }

    /** A bill that has been paid in part, a running one, and a laptop that is being paid off. */
    val open = overview(
        card("-412.30"), *spentAndPaid,
        purchases = listOf(CardPurchase(laptop, shopping))
    )

    /** Two bills were forgotten, and the limit is exceeded. */
    val overdue = overview(
        card("-2150.00", dueDay = 10), "2026-01-20" to "-900.00", "2026-02-20" to "-1100.00", "2026-03-10" to "-150.00"
    )

    val withCredit = overview(card("35.00", limit = null), "2026-02-20" to "-60.00", "2026-03-08" to "95.00")

    val withoutDays = overview(card("-412.30", statementDay = null, dueDay = null), "2026-03-10" to "-412.30")

    val pay = PayCardUiState(
        overview = open,
        transfer = GoalTransfer(
            wallets = SampleData.wallets + open.card, currencies = listOf(SampleData.usd, SampleData.eur), fromWalletId = "w1",
            toWalletId = "card", amount = "246.50", isLoading = false
        )
    )

    val payFromEuros = pay.copy(transfer = pay.transfer.copy(fromWalletId = "w3", amount = "226.78", receivedInput = "246.50"))

    val form = AddWalletUiState(
        isEditMode = true, name = "Visa", balance = "412.30", currencyCode = "USD", currencies = listOf(SampleData.usd, SampleData.eur),
        currencyLocked = true, card = CardForm(isCard = true, limit = "2000.00", statementDay = "5", dueDay = "20")
    )

    val instalments = SampleData.addTransaction.copy(
        amount = "1000", description = "Laptop", allWallets = SampleData.wallets + open.card, sourceWalletId = "card", instalments = "12"
    )

    /** What is split can't be paid in instalments. */
    val split = instalments.copy(instalments = null, parts = listOf(PartInput("expense_groceries", "900"), PartInput(amount = null)))

    val purchase = laptop
}

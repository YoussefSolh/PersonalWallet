package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AccountInterest
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.domain.util.ExpectedInterest
import com.youssefsolh.personalwallet.domain.util.InterestOutlook
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.accounts.AccountDetails
import com.youssefsolh.personalwallet.presentation.accounts.AccountForm
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardUiState
import com.youssefsolh.personalwallet.presentation.cards.CardForm
import com.youssefsolh.personalwallet.presentation.cards.OnBill
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import java.math.BigDecimal
import java.time.LocalDate

/** Kinds of accounts, debit cards and interest, on 15 April 2026. */
object AccountSamples {

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private val today = day("2026-04-15")

    val savings: Wallet = SampleData.wallets[1].copy(
        accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("2.75"), interestEvery = InterestPeriod.QUARTER, interestDay = 31,
        interestMonth = 12, isEveryday = false
    )
    val bank: Wallet = SampleData.wallets[0].copy(accountType = AccountType.BANK, lowBalance = BigDecimal("2500.00"))

    val interest = AccountDetails(
        interest = AccountInterest(
            savings,
            InterestOutlook(next = ExpectedInterest(day("2026-06-30"), BigDecimal("87.75")), toEnter = ExpectedInterest(day("2026-03-31"), BigDecimal("86.79")))
        ),
        today = today
    )

    private val visa = DebitCard("visa", bank.id, "Visa debit", 202811)
    private val month = CardOfAccount(visa, BigDecimal("318.40"), ReportBuckets.Range(0, 1))

    val cards = AccountDetails(
        cards = listOf(
            month,
            CardOfAccount(DebitCard("old", bank.id, "Old card", 202602, isActive = false), BigDecimal("0.00"), ReportBuckets.Range(0, 1))
        ),
        today = today
    )

    private val new = AddWalletUiState(currencyCode = "USD", currencies = listOf(SampleData.usd, SampleData.eur), today = today)
    val kinds = new.copy(isChoosingKind = true)
    val savingsForm = new.copy(
        name = "Savings", balance = "12800",
        account = AccountForm(AccountType.SAVINGS_ACCOUNT, rate = "2.75", every = InterestPeriod.QUARTER, isEveryday = false, lowBalance = "1000")
    )

    /** Something is owed on a card that is being added, and the app has to know which day it is due. */
    val cardWithDebt = new.copy(
        name = "Visa", balance = "412.30",
        card = CardForm(isCard = true, limit = "2000", statementDay = "5", dueDay = "20", onBill = OnBill.PART, billPart = "246.50")
    )

    val newDebitCard = DebitCardUiState(isLoading = false, name = "Visa debit", accounts = listOf(bank), accountId = bank.id, expiry = "11/28")
    val debitCard = newDebitCard.copy(isEditMode = true, card = visa, month = month)
    val insteadOfWallet = newDebitCard.copy(insteadOf = SampleData.wallets[2], name = SampleData.wallets[2].name)

    val paidWithCard = SampleData.addTransaction.copy(sourceWalletId = bank.id, allDebitCards = listOf(visa), debitCardId = visa.id)
}

package com.youssefsolh.personalwallet.longuse

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import java.math.BigDecimal

/**
 * A backup from another phone, where the euro is the default currency and all rates are counted from
 * it. One has two rates, and its second one is in use. One currency has no rate there, and one has other decimals than it usually has.
 */
fun backupOfSomebodyElse(day: Long): BackupData {
    fun wallet(id: String, coin: String, opening: String, balance: String, kind: WalletKind = WalletKind.NORMAL) = Wallet(
        id = id, name = "Their $id", balance = BigDecimal(balance), currency = coin, createdAt = day, updatedAt = day,
        openingBalance = BigDecimal(opening), kind = kind, goalAmount = BigDecimal("900.00").takeIf { kind != WalletKind.NORMAL }
    )
    /** All of them in euros, because they all have to do with the purse. */
    fun entry(id: String, type: TransactionType, amount: String, from: String?, to: String?, arrived: String? = null) = Transaction(
        id = id, amount = BigDecimal(amount), type = type, description = "Their $id",
        categoryId = if (type == TransactionType.TRANSFER) SystemCategories.TRANSFER else "their hobby",
        fromWalletId = from, toWalletId = to, timestamp = day, createdAt = day, updatedAt = day,
        originalCurrency = "EUR", defaultCurrency = "EUR", amountInDefaultCurrency = BigDecimal(amount), exchangeRate = BigDecimal.ONE,
        destinationAmount = arrived?.let(::BigDecimal)
    )
    return BackupData(
        wallets = listOf(
            wallet("purse", "EUR", "50.00", "17.50"), wallet("drawer", "LBP", "100000", "1050000"), wallet("abroad", "XAF", "5", "5"),
            wallet("boat", "GBP", "0.00", "17.00", WalletKind.SAVINGS)
        ),
        transactions = listOf(
            entry("dinner", TransactionType.EXPENSE, "12.50", from = "purse", to = null),
            entry("exchange", TransactionType.TRANSFER, "10.00", from = "purse", to = "drawer", arrived = "950000"),
            entry("saving", TransactionType.TRANSFER, "20.00", from = "purse", to = "boat", arrived = "17.00"),
            entry("sale", TransactionType.INCOME, "10.00", from = null, to = "purse").copy(categoryId = "income_other")
        ),
        categories = listOf(
            Category("their hobby", "Their hobby", "🎸", "#795548", TransactionType.EXPENSE, isCustom = true, createdAt = day, updatedAt = day)
        ),
        currencies = listOf(
            Currency("EUR", "Euro", "€", BigDecimal.ONE, isDefault = true, createdAt = day, updatedAt = day),
            Currency("USD", "US Dollar", "$", BigDecimal("1.0869"), createdAt = day, updatedAt = day),
            Currency(
                "LBP", "Lebanese Pound", "ل.ل", BigDecimal("16300"), createdAt = day, updatedAt = day, decimals = 0,
                secondRate = BigDecimal("97281.5"), usesSecondRate = true
            ),
            Currency("GBP", "British Pound", "£", BigDecimal("0.85"), isManualRate = true, createdAt = day, updatedAt = day),
            Currency("KWD", "Kuwaiti Dinar", "KD", BigDecimal("0.3337"), createdAt = day, updatedAt = day, decimals = 2),
            Currency("XAF", "CFA Franc", "F", BigDecimal.ZERO, createdAt = day, updatedAt = day, decimals = 0)
        ),
        budgets = listOf(Budget("their budget", "their hobby", BigDecimal("80.00"), "EUR", createdAt = day, updatedAt = day, carriesOver = true)),
        recurring = listOf(
            RecurringTransaction(
                id = "their rent", amount = BigDecimal("7.00"), type = TransactionType.EXPENSE, description = "Their rent",
                categoryId = "expense_rent", fromWalletId = "purse", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
                startDate = day, nextIndex = 1, createdAt = day, updatedAt = day
            )
        ),
        personDebts = listOf(
            PersonDebt("their debt", "Their friend", DebtDirection.BORROWED, BigDecimal("33.330"), "KWD", date = day, createdAt = day, updatedAt = day)
        ),
        debtPayments = listOf(DebtPayment("their payment", "their debt", BigDecimal("3.33"), day, createdAt = day)),
        circles = listOf(
            SavingsCircle(
                "their circle", "Their circle", "EUR", BigDecimal("40.00"), RecurrenceFrequency.MONTHLY, startDay = day / DAY, rounds = 2, walletId = "purse",
                createdAt = day, updatedAt = day
            )
        ),
        circleMembers = listOf(
            CircleMember("their share", "their circle", "Them", isMe = true, place = 1, createdAt = day),
            CircleMember("another share", "their circle", "Another", createdAt = day)
        ),
        circlePayments = listOf(
            CirclePayment("their part", "their circle", "their share", 1, CirclePaymentDirection.PAID_IN, BigDecimal("40.00"), day / DAY, createdAt = day)
        ),
        loans = listOf(
            Loan(
                "their loan", "Their loan", currency = "GBP", owedAtStart = BigDecimal("500.00"), startedOn = day / DAY, firstDueDay = day / DAY + 30,
                kind = LoanKind.NO_INTEREST, payment = BigDecimal("50.00"), recurringId = "their rent", createdAt = day, updatedAt = day
            )
        ),
        loanPayments = listOf(LoanPayment("their instalment", "their loan", day / DAY, principal = BigDecimal("50.00"), createdAt = day)),
        belongings = listOf(Belonging("their car", "Their car", BelongingKind.CAR, "EUR", createdAt = day, updatedAt = day)),
        belongingValues = listOf(BelongingValue("their value", "their car", day / DAY, BigDecimal("3000"), createdAt = day)),
        timestamp = day
    )
}

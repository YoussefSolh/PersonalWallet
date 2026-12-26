package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import java.math.BigDecimal
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.Wallet

/**
 * The years 1900 to 2200, in milliseconds. A day more at both ends, because a date is stored
 * as a moment, and midnight does not come at the same moment everywhere.
 */
private val DATES = -2_209_075_200_000L..7_289_740_800_000L

/** A rule that is due every day from 1900 to 2200 gets this far. */
private const val MAX_RECURRENCES = 110_000

/** The same years as numbers of days. */
private val DAYS = -25_568L..84_372L

/** Bills shared with friends and the payments of a whole circle can come to hundreds a year. A backup must never fail for them. */
private const val MAX_FREQUENT_RECORDS = 200_000

/** Far more than anyone enters by hand. The app reads these lists as a whole, wallets even at every start. */
private const val MAX_RECORDS = 10_000

/** An id is 36 characters long, the key of a photo 44 and its checksum 64. */
internal const val MAX_ID_LENGTH = 200

/** How many decimals a currency can have. Most have two, a few four, and Bitcoin would have eight. */
private val DECIMALS = 0..8

/** Enough for any emoji, some of which are put together from many characters. */
private const val MAX_ICON_LENGTH = 32
private const val MAX_COLOR_LENGTH = 32

/**
 * Fails with an IllegalArgumentException when the backup holds something the app cannot work
 * with and cannot put right either. It is asked when a backup is read and when one is written,
 * so the app never makes a backup that it would refuse later. What it writes has been through [mended] before, so this never keeps a
 * backup from being made.
 *
 * Numbers have been looked at before, when they were read; see [parseOutsideNumber].
 */
fun BackupData.requireWithinLimits() {
    listOf(wallets, categories, currencies, budgets, recurring, debitCards, circles, loans, belongings).forEach {
        require(it.size <= MAX_RECORDS) { "Too many records of one kind" }
    }
    listOf(personDebts, debtPayments, circleMembers, circlePayments, loanPayments, belongingValues).forEach {
        require(it.size <= MAX_FREQUENT_RECORDS) { "Too many records of one kind" }
    }
    requireDates(timestamp)
    wallets.forEach { it.requireWithinLimits() }
    transactions.forEach { it.requireWithinLimits() }
    categories.forEach { it.requireWithinLimits() }
    currencies.forEach { it.requireWithinLimits() }
    budgets.forEach { it.requireWithinLimits() }
    recurring.forEach { it.requireWithinLimits() }
    personDebts.forEach { it.requireWithinLimits() }
    debtPayments.forEach { it.requireWithinLimits() }
    debitCards.forEach { it.requireWithinLimits() }
    circles.forEach { it.requireWithinLimits() }
    circleMembers.forEach { it.requireWithinLimits() }
    circlePayments.forEach { it.requireWithinLimits() }
    loans.forEach { it.requireWithinLimits() }
    loanPayments.forEach { it.requireWithinLimits() }
    belongings.forEach { it.requireWithinLimits() }
    belongingValues.forEach { it.requireWithinLimits() }
    attachments.forEach { it.requireWithinLimits() }
}

/*
 * The same for one record of each kind. The repositories ask it before they store one, so that nothing gets in that a backup
 * would have to change or leave out, see [mended].
 */

internal fun Wallet.requireWithinLimits() {
    requireIds(id, currency)
    requireDates(createdAt, updatedAt, goalDate)
    requireDays(checkedUntil)
    requireDecimals(currencyDecimals)
    requireStorable(balance, openingBalance, goalAmount, creditLimit, interestRate, lowBalance, openingOnBill)
}

internal fun Transaction.requireWithinLimits() {
    requireMoments()
    requireIds(id, categoryId, fromWalletId, toWalletId, relatedTransactionId, importId, debitCardId)
    requireIds(originalCurrency, defaultCurrency)
    requireStorable(amount, amountInDefaultCurrency, exchangeRate, destinationAmount, sharedTotal)
    parts.forEach { requireStorable(it.amount) }
}

internal fun Transaction.requireMoments() = requireDates(timestamp, createdAt, updatedAt)

internal fun Category.requireWithinLimits() {
    requireIds(id, parentId)
    requireDates(createdAt, updatedAt)
}

internal fun Currency.requireWithinLimits() {
    requireIds(code)
    requireDates(createdAt, updatedAt, lastRateUpdate)
    requireDecimals(decimals)
    requireStorable(exchangeRateToDefault, secondRate)
}

internal fun Budget.requireWithinLimits() {
    requireIds(id, categoryId, currency)
    requireDates(startDate, createdAt, updatedAt)
    requireStorable(amount)
}

internal fun RecurringTransaction.requireWithinLimits() {
    requireIds(id, categoryId, fromWalletId, toWalletId, debitCardId)
    requireDates(startDate, endDate, createdAt, updatedAt)
    requireDays(trialEndsOn, amountChangedOn)
    require(nextIndex in 0..MAX_RECURRENCES) { "A counter is out of range" }
    requireStorable(amount, instalmentTotal, previousAmount)
}

internal fun PersonDebt.requireWithinLimits() {
    requireIds(id, currency, transactionId, expenseId)
    requireDates(date, dueDate, createdAt, updatedAt)
    requirePositive(amount)
}

internal fun DebtPayment.requireWithinLimits() {
    requireIds(id, debtId, transactionId, setOffId)
    requireDates(date, createdAt)
    requirePositive(amount)
}

internal fun DebitCard.requireWithinLimits() {
    requireIds(id, walletId)
    requireDates(createdAt, updatedAt)
}

internal fun SavingsCircle.requireWithinLimits() {
    requireIds(id, currency, walletId)
    requireDates(createdAt, updatedAt)
    requireDays(startDay, closedDay, settledDay)
    requirePositive(contribution)
}

internal fun CircleMember.requireWithinLimits() {
    requireIds(id, circleId)
    requireDates(createdAt)
}

internal fun CirclePayment.requireWithinLimits() {
    requireIds(id, circleId, memberId, transactionId)
    requireDates(createdAt)
    requireDays(day)
    requirePositive(amount)
}

internal fun Loan.requireWithinLimits() {
    requireIds(id, currency, walletId, recurringId, receivedTransactionId)
    requireDates(createdAt, updatedAt)
    requireDays(startedOn, firstDueDay)
    requireNotNegative(owedAtStart, payment)
    requireStorable(borrowed, ratePerYear)
}

internal fun LoanPayment.requireWithinLimits() {
    requireIds(id, loanId, transactionId, interestTransactionId)
    requireDates(createdAt)
    requireDays(day, dueDay)
    requireStorable(principal, interest, extra)
}

internal fun Belonging.requireWithinLimits() {
    requireIds(id, currency)
    requireDates(createdAt, updatedAt)
    requireStorable(quantity)
}

internal fun BelongingValue.requireWithinLimits() {
    requireIds(id, belongingId)
    requireDates(createdAt)
    requireDays(day)
    requireNotNegative(value)
}

internal fun Attachment.requireWithinLimits() {
    requireIds(id, recordId, fileName, fileKey, checksum)
    requireDates(createdAt)
}

/** Ids and currency codes tie the records together, so they cannot be shortened like other texts. */
private fun requireIds(vararg ids: String?) =
    ids.forEach { require(it == null || it.length <= MAX_ID_LENGTH) { "An id is too long" } }

private fun requireDates(vararg dates: Long?) =
    dates.forEach { require(it == null || it in DATES) { "A date is out of range" } }

private fun requireDays(vararg days: Long?) =
    days.forEach { require(it == null || it in DAYS) { "A day is out of range" } }

private fun requireDecimals(decimals: Int) = require(decimals in DECIMALS) { "A currency has too many decimals" }

/** Fails with AMOUNT_TOO_LARGE, which the forms have words for. */
private fun requireStorable(vararg numbers: BigDecimal?) = numbers.forEach { it?.requireStorable() }

private fun requirePositive(amount: BigDecimal) {
    requireStorable(amount)
    require(amount.signum() > 0) { "An amount is not above zero" }
}

private fun requireNotNegative(vararg amounts: BigDecimal) {
    requireStorable(*amounts)
    amounts.forEach { require(it.signum() >= 0) { "An amount is below zero" } }
}

/** The nearest moment, day, number of dates and number of decimals that there is room for. */
internal fun Long.toNearestDate(): Long = coerceIn(DATES)
internal fun Long.isStorableDate(): Boolean = this in DATES
internal val LAST_STORABLE_DATE: Long = DATES.last
internal fun Long.toNearestDay(): Long = coerceIn(DAYS)
internal fun Int.toNearestCounter(): Int = coerceIn(0, MAX_RECURRENCES)
internal fun Int.toNearestDecimals(): Int = coerceIn(DECIMALS)

/** The newest of these, as many as there is room for. */
internal fun <T> List<T>.newest(isFrequent: Boolean = false, changedAt: (T) -> Long): List<T> {
    val most = if (isFrequent) MAX_FREQUENT_RECORDS else MAX_RECORDS
    if (size <= most) return this
    val kept = indices.sortedByDescending { changedAt(this[it]) }.take(most).toHashSet()
    return filterIndexed { index, _ -> index in kept }
}

/** The backup with every text cut to the length there is room for. */
fun BackupData.withTextsCut(): BackupData = copy(
    wallets = wallets.map {
        it.copy(name = it.name.cutTo(Limits.NAME_LENGTH), currencySymbol = it.currencySymbol.cutTo(Limits.SYMBOL_LENGTH))
    },
    // Only where needed: there can be tens of thousands
    transactions = transactions.map {
        val hasLongText = it.description.length > Limits.DESCRIPTION_LENGTH ||
            it.parts.any { part -> part.description.length > Limits.DESCRIPTION_LENGTH }
        if (hasLongText || it.tags.isNotEmpty()) {
            it.copy(
                description = it.description.cutTo(Limits.DESCRIPTION_LENGTH),
                parts = it.parts.map { part -> part.copy(description = part.description.cutTo(Limits.DESCRIPTION_LENGTH)) },
                tags = it.tags.tidyTags()
            )
        } else {
            it
        }
    },
    categories = categories.map {
        it.copy(
            name = it.name.cutTo(Limits.NAME_LENGTH),
            icon = it.icon.cutTo(MAX_ICON_LENGTH),
            color = it.color.cutTo(MAX_COLOR_LENGTH)
        )
    },
    currencies = currencies.map {
        it.copy(name = it.name.cutTo(Limits.NAME_LENGTH), symbol = it.symbol.cutTo(Limits.SYMBOL_LENGTH))
    },
    debitCards = debitCards.map { it.copy(name = it.name.cutTo(Limits.NAME_LENGTH)) },
    recurring = recurring.map { it.withTextsCut() },
    personDebts = personDebts.map {
        it.copy(person = it.person.cutTo(Limits.NAME_LENGTH), description = it.description.cutTo(Limits.DESCRIPTION_LENGTH))
    },
    circles = circles.map { it.withTextsCut() },
    circleMembers = circleMembers.map { it.withTextsCut() },
    loans = loans.map { it.withTextsCut() },
    belongings = belongings.map { it.withTextsCut() }
)

internal fun RecurringTransaction.withTextsCut() = copy(description = description.cutTo(Limits.DESCRIPTION_LENGTH))
internal fun SavingsCircle.withTextsCut() = copy(name = name.cutTo(Limits.NAME_LENGTH), note = note.cutTo(Limits.DESCRIPTION_LENGTH))
internal fun CircleMember.withTextsCut() = copy(name = name.cutTo(Limits.NAME_LENGTH))
internal fun Loan.withTextsCut() =
    copy(name = name.cutTo(Limits.NAME_LENGTH), lender = lender.cutTo(Limits.NAME_LENGTH), note = note.cutTo(Limits.DESCRIPTION_LENGTH))
internal fun Belonging.withTextsCut() =
    copy(name = name.cutTo(Limits.NAME_LENGTH), note = note.cutTo(Limits.DESCRIPTION_LENGTH), unit = unit?.cutTo(Limits.NAME_LENGTH))

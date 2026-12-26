package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import java.math.BigDecimal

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
 * so the app never makes a backup that it would refuse later.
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
    wallets.forEach {
        requireIds(it.id, it.currency)
        requireDates(it.createdAt, it.updatedAt, it.goalDate)
        requireDays(it.checkedUntil)
        requireDecimals(it.currencyDecimals)
    }
    transactions.forEach {
        requireIds(it.id, it.categoryId, it.fromWalletId, it.toWalletId, it.relatedTransactionId, it.importId, it.debitCardId)
        requireIds(it.originalCurrency, it.defaultCurrency)
        requireDates(it.timestamp, it.createdAt, it.updatedAt)
    }
    categories.forEach {
        requireIds(it.id, it.parentId)
        requireDates(it.createdAt, it.updatedAt)
    }
    currencies.forEach {
        requireIds(it.code)
        requireDates(it.createdAt, it.updatedAt, it.lastRateUpdate)
        requireDecimals(it.decimals)
    }
    budgets.forEach {
        requireIds(it.id, it.categoryId, it.currency)
        requireDates(it.startDate, it.createdAt, it.updatedAt)
    }
    recurring.forEach {
        requireIds(it.id, it.categoryId, it.fromWalletId, it.toWalletId, it.debitCardId)
        requireDates(it.startDate, it.endDate, it.createdAt, it.updatedAt)
        requireDays(it.trialEndsOn, it.amountChangedOn)
        require(it.nextIndex in 0..MAX_RECURRENCES) { "A counter is out of range" }
    }
    personDebts.forEach {
        requireIds(it.id, it.currency, it.transactionId, it.expenseId)
        requireDates(it.date, it.dueDate, it.createdAt, it.updatedAt)
        requirePositive(it.amount)
    }
    debtPayments.forEach {
        requireIds(it.id, it.debtId, it.transactionId)
        requireDates(it.date, it.createdAt)
        requirePositive(it.amount)
    }
    debitCards.forEach {
        requireIds(it.id, it.walletId)
        requireDates(it.createdAt, it.updatedAt)
    }
    circles.forEach {
        requireIds(it.id, it.currency, it.walletId)
        requireDates(it.createdAt, it.updatedAt)
        requireDays(it.startDay, it.closedDay, it.settledDay)
        requirePositive(it.contribution)
    }
    circleMembers.forEach {
        requireIds(it.id, it.circleId)
        requireDates(it.createdAt)
    }
    circlePayments.forEach {
        requireIds(it.id, it.circleId, it.memberId, it.transactionId)
        requireDates(it.createdAt)
        requireDays(it.day)
        requirePositive(it.amount)
    }
    loans.forEach {
        requireIds(it.id, it.currency, it.walletId, it.recurringId, it.receivedTransactionId)
        requireDates(it.createdAt, it.updatedAt)
        requireDays(it.startedOn, it.firstDueDay)
        requireNotNegative(it.owedAtStart, it.payment)
    }
    loanPayments.forEach {
        requireIds(it.id, it.loanId, it.transactionId, it.interestTransactionId)
        requireDates(it.createdAt)
        requireDays(it.day, it.dueDay)
    }
    belongings.forEach {
        requireIds(it.id, it.currency)
        requireDates(it.createdAt, it.updatedAt)
    }
    belongingValues.forEach {
        requireIds(it.id, it.belongingId)
        requireDates(it.createdAt)
        requireDays(it.day)
        requireNotNegative(it.value)
    }
    attachments.forEach {
        requireIds(it.id, it.recordId, it.fileName, it.fileKey, it.checksum)
        requireDates(it.createdAt)
    }
}

/** Ids and currency codes tie the records together, so they cannot be shortened like other texts. */
private fun requireIds(vararg ids: String?) =
    ids.forEach { require(it == null || it.length <= MAX_ID_LENGTH) { "An id is too long" } }

private fun requireDates(vararg dates: Long?) =
    dates.forEach { require(it == null || it in DATES) { "A date is out of range" } }

private fun requireDays(vararg days: Long?) =
    days.forEach { require(it == null || it in DAYS) { "A day is out of range" } }

private fun requireDecimals(decimals: Int) = require(decimals in DECIMALS) { "A currency has too many decimals" }

private fun requirePositive(amount: BigDecimal) = require(amount.signum() > 0) { "An amount is not above zero" }

private fun requireNotNegative(vararg amounts: BigDecimal) =
    amounts.forEach { require(it.signum() >= 0) { "An amount is below zero" } }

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
    recurring = recurring.map { it.copy(description = it.description.cutTo(Limits.DESCRIPTION_LENGTH)) },
    personDebts = personDebts.map {
        it.copy(person = it.person.cutTo(Limits.NAME_LENGTH), description = it.description.cutTo(Limits.DESCRIPTION_LENGTH))
    },
    circles = circles.map { it.copy(name = it.name.cutTo(Limits.NAME_LENGTH), note = it.note.cutTo(Limits.DESCRIPTION_LENGTH)) },
    circleMembers = circleMembers.map { it.copy(name = it.name.cutTo(Limits.NAME_LENGTH)) },
    loans = loans.map {
        it.copy(
            name = it.name.cutTo(Limits.NAME_LENGTH), lender = it.lender.cutTo(Limits.NAME_LENGTH), note = it.note.cutTo(Limits.DESCRIPTION_LENGTH)
        )
    },
    belongings = belongings.map {
        it.copy(
            name = it.name.cutTo(Limits.NAME_LENGTH), note = it.note.cutTo(Limits.DESCRIPTION_LENGTH), unit = it.unit?.cutTo(Limits.NAME_LENGTH)
        )
    }
)

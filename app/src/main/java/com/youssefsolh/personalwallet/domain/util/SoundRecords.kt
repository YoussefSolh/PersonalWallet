package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal

private val RATES = BigDecimal.ZERO..BigDecimal(Limits.RATE_PER_YEAR)

/** Of a loan that was changed on its way: those that are over, and as many as a plan can have from then on. */
private val LOAN_PAYMENTS = 1..2 * Limits.LOAN_PAYMENTS

/*
 * What the repositories ask before they store something. Beyond [requireWithinLimits] these are the numbers that a restore would change.
 * One that is on its way out may be anything, or nobody could get rid of it.
 */

internal fun SavingsCircle.sound(): SavingsCircle {
    if (isDeleted) return this
    requireWithinLimits()
    require(rounds in 1..Limits.CIRCLE_ROUNDS) { "A circle has too many rounds" }
    return withTextsCut()
}

internal fun CircleMember.sound(): CircleMember {
    requireWithinLimits()
    require(place == null || place in 1..Limits.CIRCLE_ROUNDS) { "There is no such place" }
    return withTextsCut()
}

internal fun CirclePayment.sound(): CirclePayment {
    requireWithinLimits()
    require(round in 1..Limits.CIRCLE_ROUNDS) { "There is no such round" }
    return this
}

internal fun Loan.sound(): Loan {
    if (isDeleted) return this
    requireWithinLimits()
    require(ratePerYear in RATES) { "No loan costs that much" }
    require(numberOfPayments == null || numberOfPayments in LOAN_PAYMENTS) { "A loan has too many payments" }
    require(borrowed == null || borrowed.signum() > 0) { "Nothing was borrowed" }
    return withTextsCut()
}

internal fun Belonging.sound(): Belonging {
    if (isDeleted) return this
    requireWithinLimits()
    require(quantity == null || quantity.signum() > 0) { "There is nothing of it" }
    return withTextsCut()
}

internal fun RecurringTransaction.sound(): RecurringTransaction {
    requireWithinLimits()
    require(previousAmount == null || previousAmount.signum() > 0) { "It never cost nothing or less" }
    return withTextsCut()
}

/**
 * The backup without what belongs to a circle, a loan or a belonging that is not in it, and without links that lead nowhere.
 * What has gone through a wallet stays there in any case, and so does the record of it: a payment whose transaction is
 * missing is still a payment. To be asked while the records still have the ids of the file.
 */
fun BackupData.withSoundRecords(): BackupData {
    val walletIds = wallets.mapTo(HashSet()) { it.id }
    val transactionIds = transactions.mapTo(HashSet()) { it.id }
    val ruleIds = recurring.mapTo(HashSet()) { it.id }
    val circleIds = circles.mapTo(HashSet()) { it.id }
    val members = circleMembers.filter { it.circleId in circleIds }
    val circleOfMember = members.associate { it.id to it.circleId }
    val roundsOf = circles.associate { it.id to it.rounds.coerceIn(1, Limits.CIRCLE_ROUNDS) }
    val loanIds = loans.mapTo(HashSet()) { it.id }
    val belongingIds = belongings.mapTo(HashSet()) { it.id }
    val rulesOfLoans = loans.mapNotNullTo(HashSet()) { it.recurringId }
    val halves = debtPayments.mapNotNull { it.setOffId }.groupingBy { it }.eachCount()
    fun String?.ifIn(ids: Set<String>) = this?.takeIf { it in ids }

    return copy(
        transactions = transactions.map {
            // Only an expense can be shared. Anything else with a total could never be changed again
            val isSound = it.sharedTotal == null || it.type == TransactionType.EXPENSE && it.sharedTotal.signum() > 0
            if (isSound) it else it.copy(sharedTotal = null)
        },
        recurring = recurring.map { rule ->
            val hasPriceChange = rule.previousAmount != null && rule.previousAmount.signum() > 0 && rule.amountChangedOn != null
            rule.copy(
                previousAmount = rule.previousAmount.takeIf { hasPriceChange },
                amountChangedOn = rule.amountChangedOn.takeIf { hasPriceChange },
                // Without its loan nobody could change what it books, so it goes on as an ordinary expense
                categoryId = if (rule.categoryId == SystemCategories.LOAN_REPAID && rule.id !in rulesOfLoans) DefaultCategories.LOANS else rule.categoryId
            )
        },
        personDebts = personDebts.map { it.copy(expenseId = it.expenseId.ifIn(transactionIds)) },
        // What was paid off stays paid off, also when the other half is missing
        debtPayments = debtPayments.map { if (it.setOffId == null || halves[it.setOffId] == 2) it else it.copy(setOffId = null) },
        circles = circles.map { it.copy(rounds = roundsOf.getValue(it.id), walletId = it.walletId.ifIn(walletIds)) },
        circleMembers = members.map { member -> member.copy(place = member.place?.takeIf { it in 1..roundsOf.getValue(member.circleId) }) },
        circlePayments = circlePayments.filter { circleOfMember[it.memberId] == it.circleId }.map {
            it.copy(round = it.round.coerceIn(1, Limits.CIRCLE_ROUNDS), transactionId = it.transactionId.ifIn(transactionIds))
        },
        loans = loans.map { loan ->
            loan.copy(
                borrowed = loan.borrowed?.takeIf { it.signum() > 0 },
                ratePerYear = loan.ratePerYear.coerceIn(RATES),
                numberOfPayments = loan.numberOfPayments?.takeIf { it in LOAN_PAYMENTS },
                walletId = loan.walletId.ifIn(walletIds),
                recurringId = loan.recurringId.ifIn(ruleIds),
                receivedTransactionId = loan.receivedTransactionId.ifIn(transactionIds)
            )
        },
        loanPayments = loanPayments.filter { it.loanId in loanIds }.map {
            it.copy(transactionId = it.transactionId.ifIn(transactionIds), interestTransactionId = it.interestTransactionId.ifIn(transactionIds))
        },
        belongings = belongings.map { belonging -> belonging.copy(quantity = belonging.quantity?.takeIf { it.signum() > 0 }) },
        // One for each day. The app has only one, and in a file the last one counts
        belongingValues = belongingValues.filter { it.belongingId in belongingIds }.associateBy { it.belongingId to it.day }.values.toList()
    )
}

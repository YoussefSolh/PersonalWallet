package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.importing.ImportException
import com.youssefsolh.personalwallet.domain.importing.ImportFailure
import com.youssefsolh.personalwallet.domain.circles.HowPaid
import com.youssefsolh.personalwallet.domain.circles.SavingsCircleUseCase
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.repository.LoanRepository
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.ObserveCardUseCase
import com.youssefsolh.personalwallet.domain.usecase.RuleOwner
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.withoutThoseOf
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** What it takes to undo the answer to a planned payment. */
sealed interface AnsweredPayment {
    class RuleDate(val ruleId: String, val index: Int, val added: Transaction, val before: RecurringTransaction) : AnsweredPayment
    class CircleRound(val circleId: String, val paymentIds: Set<String>) : AnsweredPayment
}

/**
 * The payments that a wallet is waiting for: dates of recurring transactions, bills, payments of loans, and the rounds of
 * savings circles. A line of the bank that is one of them is answered in the same way as everywhere else in the app.
 */
class OpenPayments @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository,
    private val circles: CircleRepository,
    private val loans: LoanRepository,
    private val ruleOwner: RuleOwner,
    private val answerBill: AnswerBillUseCase,
    private val undoAddedBill: UndoAddedBillUseCase,
    private val savingsCircles: SavingsCircleUseCase,
    private val cards: ObserveCardUseCase
) {
    /** Those of [wallet] up to the day [until], also what is late. [categoryNames] has the names of a category by its id. */
    suspend fun of(wallet: Wallet, until: Long, categoryNames: (String) -> List<String> = { emptyList() }): List<OpenPayment> {
        val currencies = walletRepository.getAllWallets().first().associate { it.id to it.currency }
        val ofRules = ruleOwner.withPlans(recurringRepository.getAll()).first().flatMap { rule ->
            // Of a loan nobody can pay more than all that is to come
            val most = if (ruleOwner.owns(rule)) rule.plan?.fold(BigDecimal.ZERO) { sum, step -> sum + step.amount } ?: rule.amount else null
            val names = categoryNames(rule.categoryId)
            rule.openDates(LocalDays.end(until)).mapNotNull { (index, date) ->
                rule.changeIn(wallet, currencies, index)?.let {
                    OpenPayment(LineTarget.RuleDate(rule.id, index), LocalDays.number(date), it, rule.description, rule.categoryId, names, most)
                }
            }
        }
        val ofCircles = circles.observeAll().first().filter { it.circle.currency == wallet.currency && (it.circle.walletId ?: wallet.id) == wallet.id }
            .flatMap { circle ->
                circle.book().planned(until).map { plan ->
                    val isPot = plan.direction == CirclePaymentDirection.GOT_POT
                    OpenPayment(
                        LineTarget.CircleRound(circle.circle.id, plan.round, isPot), plan.day, if (isPot) plan.amount else plan.amount.negate(), circle.circle.name,
                        most = plan.amount
                    )
                }
            }
        return ofRules + ofCircles
    }

    /** Which of these [transactions] of the [wallet] a rule has booked, with the rule. Only those since the moment [since]. */
    suspend fun bookedBy(wallet: Wallet, transactions: List<Transaction>, since: Long): Map<String, RecurringTransaction> {
        val rules = recurringRepository.getAll().first().filter { !ruleOwner.owns(it) && (it.fromWalletId == wallet.id || it.toWalletId == wallet.id) }
        val booked = HashMap<String, RecurringTransaction>()
        for (rule in rules) {
            val others = transactions.withoutThoseOf(listOf(rule), since).mapTo(HashSet()) { it.id }
            transactions.forEach { if (it.id !in others) booked.putIfAbsent(it.id, rule) }
        }
        return booked
    }

    /** The bills of credit cards in the currency of [wallet], as they stand on the [day]. */
    suspend fun cardBills(wallet: Wallet, day: Long): List<OpenCardBill> =
        cards.observeAll().first().filter { it.card.id != wallet.id && it.card.currency == wallet.currency }.flatMap { history ->
            val standing = history.standingOn(LocalDays.start(day))
            standing.bills.filter { it.isMade(day) && !it.isPaid }.map { bill ->
                OpenCardBill(
                    cardId = history.card.id,
                    cardName = history.card.name,
                    days = bill.closingDay + 1..(bill.dueDay ?: (bill.closingDay + USUAL_DAYS)) + DAYS_LATE,
                    amounts = listOf(bill.open, standing.due, bill.spent).filter { it.signum() > 0 }.distinct(),
                    dueDay = bill.dueDay
                )
            }
        }

    /** Everything that decides what is open, for noticing when it changes. */
    suspend fun observe(): Flow<Any> = combine(recurringRepository.getAll(), loans.observeAll(), circles.observeAll()) { rules, ofLoans, ofCircles ->
        Triple(rules, ofLoans, ofCircles)
    }

    /** Null when it has nothing to do with the wallet, or when nobody knows yet how much arrives there. */
    private fun RecurringTransaction.changeIn(wallet: Wallet, currencies: Map<String, String>, index: Int): BigDecimal? = when {
        fromWalletId == wallet.id -> amountOf(index).negate()
        toWalletId != wallet.id -> null
        type == TransactionType.TRANSFER && currencies[fromWalletId] != wallet.currency -> null
        else -> amountOf(index)
    }

    /**
     * Answers a payment with [line], and returns the transactions it became together with the way back. A date of a rule can only
     * be answered after those before it. So it is always the next open one that counts as paid, and the others go on waiting.
     */
    suspend fun answer(target: LineTarget.Planned, line: BankLine, walletId: String, time: Long, now: Long): Pair<List<String>, AnsweredPayment> = when (target) {
        is LineTarget.RuleDate -> {
            val rule = recurringRepository.getById(target.ruleId) ?: throw outdated()
            // Skipped or booked in the meantime. The next date is another payment
            if (rule.nextIndex > target.index) throw outdated()
            var added: Transaction? = null
            // An amount that is said is a new price for a subscription, and here it is the one that was expected
            val amount = line.change.abs().takeIf { it.compareTo(rule.nextAmount) != 0 }
            if (!answerBill.add(rule.id, rule.nextIndex, now, amount, time) { added = it }.getOrThrow()) throw outdated()
            val transaction = checkNotNull(added)
            // The payment of a loan is two transactions
            val payment = loans.findByTransaction(transaction.id)?.payments?.firstOrNull { transaction.id == it.transactionId || transaction.id == it.interestTransactionId }
            val ids = if (payment == null) listOf(transaction.id) else listOfNotNull(payment.transactionId, payment.interestTransactionId)
            ids to AnsweredPayment.RuleDate(rule.id, rule.nextIndex, transaction, rule)
        }

        is LineTarget.CircleRound -> {
            val book = circles.getById(target.circleId)?.book() ?: throw outdated()
            val how = HowPaid(line.day, walletId)
            val shares = book.mine.filter { !target.isPot || it.place == target.round }.mapTo(HashSet()) { it.id }
            val paid = if (target.isPot) {
                savingsCircles.getPot(target.circleId, shares, how, line.change.abs())
            } else {
                savingsCircles.payIn(target.circleId, target.round, shares, how, line.change.abs())
            }.getOrThrow()
            if (paid.isEmpty()) throw outdated()
            paid.mapNotNull { it.transactionId }.distinct() to AnsweredPayment.CircleRound(target.circleId, paid.mapTo(HashSet()) { it.id })
        }
    }

    suspend fun undo(answered: AnsweredPayment, now: Long) {
        val isUndone = when (answered) {
            is AnsweredPayment.RuleDate -> undoAddedBill(answered.ruleId, answered.index, answered.added, now, answered.before).getOrThrow()
            is AnsweredPayment.CircleRound -> savingsCircles.undo(answered.circleId, answered.paymentIds).getOrThrow() != null
        }
        if (!isUndone) throw DomainException(DomainError.UNDO_NOT_POSSIBLE, "The payment was answered again since")
    }

    private fun outdated() = ImportException(ImportFailure.CHOICE_OUTDATED)

    private companion object {
        /** So long after a bill was made it is due with most banks. */
        const val USUAL_DAYS = 25L
        const val DAYS_LATE = 10L
    }
}

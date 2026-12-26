package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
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
import java.math.BigDecimal
import org.junit.Test

/** Files in which something does not fit together: what can be used is used, and nothing leads nowhere. */
class SoundRecordsTest {

    private fun file(change: BackupData.() -> BackupData) = BackupData(emptyList(), emptyList(), emptyList()).change().withSoundRecords()

    private val wallet = Wallet("w", "Cash", BigDecimal.TEN)
    private val transaction = Transaction("t", BigDecimal.ONE, TransactionType.EXPENSE, "", "c", "w", null)
    private val circle = SavingsCircle("o", "Family", "USD", BigDecimal.TEN, RecurrenceFrequency.MONTHLY, startDay = 1, rounds = 3)
    private val share = CircleMember("m", "o", "Kim", place = 2)
    private val payment = CirclePayment("p", "o", "m", 1, CirclePaymentDirection.PAID_IN, BigDecimal.TEN, day = 1)
    private val loan = Loan(
        "l", "Car", currency = "USD", owedAtStart = BigDecimal.TEN, startedOn = 1, firstDueDay = 1, kind = LoanKind.EQUAL_PAYMENTS, payment = BigDecimal.ONE
    )
    private fun rule(id: String, category: String = "c") = RecurringTransaction(
        id, BigDecimal.TEN, TransactionType.EXPENSE, "", category, "w", null, RecurrenceFrequency.MONTHLY, startDate = 0
    )

    @Test
    fun `what belongs to nothing is left out`() {
        val sound = file {
            copy(
                circles = listOf(circle, circle.copy(id = "o2")), circleMembers = listOf(share, share.copy(id = "m2", circleId = "gone")),
                // The last one says that it is for another circle than its share
                circlePayments = listOf(payment, payment.copy(id = "p2", memberId = "gone"), payment.copy(id = "p3", circleId = "o2")),
                loans = listOf(loan), loanPayments = listOf("l", "gone").map { LoanPayment(it, it, day = 1, principal = BigDecimal.ONE) },
                belongings = listOf(Belonging("b", "Ring", BelongingKind.GOLD, "USD")),
                belongingValues = listOf(BelongingValue("v", "b", 1, BigDecimal.ONE), BelongingValue("v2", "b", 1, BigDecimal.TEN), BelongingValue("v3", "gone", 1, BigDecimal.ONE))
            )
        }
        assertThat(sound.circleMembers).containsExactly(share)
        assertThat(sound.circlePayments).containsExactly(payment)
        assertThat(sound.loanPayments.map { it.id }).containsExactly("l")
        assertThat(sound.belongingValues.map { it.id }).containsExactly("v2")
    }

    @Test
    fun `what was set off keeps its link as long as both halves are there, also under new ids`() {
        fun half(id: String, setOffId: String?) = DebtPayment(id, "d", BigDecimal.ONE, date = 1, createdAt = 1, setOffId = setOffId)
        val sound = file { copy(debtPayments = listOf(half("a", "x"), half("b", "x"), half("c", "alone"), half("e", null))) }
        assertThat(sound.debtPayments.map { it.setOffId }).containsExactly("x", "x", null, null).inOrder()
        val renewed = sound.withFreshIds().debtPayments.map { it.setOffId }
        assertThat(renewed[0]).isNotEqualTo("x")
        assertThat(renewed).containsExactly(renewed[0], renewed[0], null, null).inOrder()
    }

    @Test
    fun `a link that leads nowhere goes, and the record stays`() {
        val sound = file {
            copy(
                wallets = listOf(wallet), transactions = listOf(transaction),
                personDebts = listOf("t", "gone").map { PersonDebt(it, "Sam", DebtDirection.LENT, BigDecimal.ONE, "USD", date = 1, expenseId = it) },
                circles = listOf(circle.copy(walletId = "gone")), circleMembers = listOf(share),
                circlePayments = listOf(payment.copy(transactionId = "t"), payment.copy(id = "p2", transactionId = "gone")),
                loans = listOf(loan.copy(walletId = "w", recurringId = "gone", receivedTransactionId = "gone")),
                loanPayments = listOf(LoanPayment("n", "l", 1, principal = BigDecimal.ONE, transactionId = "gone", interestTransactionId = "t"))
            )
        }
        assertThat(sound.personDebts.map { it.expenseId }).containsExactly("t", null).inOrder()
        assertThat(sound.circles.single().walletId).isNull()
        assertThat(sound.circlePayments.map { it.transactionId }).containsExactly("t", null).inOrder()
        assertThat(sound.loans.single().run { listOf(walletId, recurringId, receivedTransactionId) }).containsExactly("w", null, null).inOrder()
        assertThat(sound.loanPayments.single().run { listOf(transactionId, interestTransactionId) }).containsExactly(null, "t").inOrder()
        assertThat(sound.transactions).containsExactly(transaction)
    }

    @Test
    fun `numbers that can't be are brought back to what can, or left out`() {
        val sound = file {
            copy(
                transactions = listOf(transaction.copy(sharedTotal = BigDecimal("-5"))),
                circles = listOf(circle.copy(rounds = Int.MAX_VALUE), circle.copy(id = "o2", rounds = -1)),
                circleMembers = listOf(share.copy(place = 0), share.copy(id = "m2", place = 1_001), share.copy(id = "m3", place = 1_000)),
                circlePayments = listOf(payment.copy(round = -7)),
                loans = listOf(
                    loan.copy(borrowed = BigDecimal("-1"), ratePerYear = BigDecimal("-3"), numberOfPayments = 0),
                    loan.copy(id = "l2", ratePerYear = BigDecimal("1E9"), numberOfPayments = Int.MAX_VALUE)
                ),
                belongings = listOf(Belonging("b", "Ring", BelongingKind.GOLD, "USD", quantity = BigDecimal.ZERO))
            )
        }
        assertThat(sound.transactions.single().sharedTotal).isNull()
        assertThat(sound.circles.map { it.rounds }).containsExactly(1_000, 1).inOrder()
        assertThat(sound.circleMembers.map { it.place }).containsExactly(null, null, 1_000).inOrder()
        assertThat(sound.circlePayments.single().round).isEqualTo(1)
        assertThat(sound.loans.first().run { listOf(borrowed, numberOfPayments) }).containsExactly(null, null)
        assertThat(sound.loans.map { it.ratePerYear.toInt() }).containsExactly(0, 10_000).inOrder()
        assertThat(sound.loans.last().numberOfPayments).isNull()
        assertThat(sound.belongings.single().quantity).isNull()
    }

    @Test
    fun `only an expense has a total that was paid for all`() {
        val shared = transaction.copy(sharedTotal = BigDecimal("60"))
        val sound = file {
            copy(transactions = listOf(shared, shared.copy(id = "i", type = TransactionType.INCOME), shared.copy(id = "m", type = TransactionType.TRANSFER)))
        }
        assertThat(sound.transactions.map { it.sharedTotal }).containsExactly(BigDecimal("60"), null, null).inOrder()
        assertThat(sound.transactions.map { it.amount }).containsExactly(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)
    }

    @Test
    fun `half of a price change is none, and a rule for a loan that is gone goes on as an ordinary expense`() {
        val sound = file {
            copy(
                recurring = listOf(
                    rule("whole").copy(previousAmount = BigDecimal.ONE, amountChangedOn = 5), rule("half").copy(previousAmount = BigDecimal.ONE),
                    rule("lost", SystemCategories.LOAN_REPAID), rule("used", SystemCategories.LOAN_REPAID)
                ),
                loans = listOf(loan.copy(recurringId = "used"))
            )
        }
        assertThat(sound.recurring.map { it.previousAmount }).containsExactly(BigDecimal.ONE, null, null, null).inOrder()
        assertThat(sound.recurring.map { it.categoryId }).containsExactly("c", "c", DefaultCategories.LOANS, SystemCategories.LOAN_REPAID).inOrder()
    }
}

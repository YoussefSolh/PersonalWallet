package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.BackupFlaw
import com.youssefsolh.personalwallet.domain.model.Belonging
import com.youssefsolh.personalwallet.domain.model.BelongingKind
import com.youssefsolh.personalwallet.domain.model.BelongingValue
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePayment
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.Loan
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.LoanPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.RecordKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import org.junit.Test

/** What becomes of a backup that has no room for something, record by record. */
class BackupMenderTest {

    private val empty = BackupData(emptyList(), emptyList(), emptyList())
    private val next = 1_798_000_000_000L
    private val rule = RecurringTransaction(
        "r", BigDecimal("10.00"), TransactionType.EXPENSE, "Bus", "c", "w", null, RecurrenceFrequency.YEARLY,
        startDate = Recurrence.date(next, RecurrenceFrequency.YEARLY, -200), nextIndex = 200, createdAt = 1, updatedAt = 1,
        endDate = Recurrence.date(next, RecurrenceFrequency.YEARLY, 9)
    )

    @Test
    fun `a rule that was counted from too long ago goes on with the same date`() {
        val mended = empty.copy(recurring = listOf(rule.copy(instalmentTotal = BigDecimal("2095.00")))).mended()
        mended.requireWithinLimits()
        val arrived = mended.recurring.single()
        assertThat(listOf(arrived.nextDate, arrived.nextIndex, arrived.times, arrived.endDate)).containsExactly(next, 0, 10, rule.endDate).inOrder()
        assertThat(arrived.hasEnded).isFalse()
        // Nine times ten and the rest
        assertThat(arrived.instalmentTotal).isEquivalentAccordingToCompareTo(BigDecimal("95"))
        assertThat(arrived.amountToCome).isEquivalentAccordingToCompareTo(BigDecimal("95"))
        // Nobody would see a difference, so there is nothing to put right
        assertThat(mended.flaws).isEmpty()
    }

    @Test
    fun `a rule with another flaw keeps its next date as well, and one without any stays as it is`() {
        val mended = empty.copy(recurring = listOf(rule.copy(createdAt = Long.MAX_VALUE), rule.copy(id = "2", startDate = next, nextIndex = 3))).mended()
        assertThat(mended.recurring.map { it.nextDate }).containsExactly(next, Recurrence.date(next, RecurrenceFrequency.YEARLY, 3)).inOrder()
        assertThat(mended.recurring.last().nextIndex).isEqualTo(3)
        assertThat(mended.flaws).containsExactly(BackupFlaw(RecordKind.RECURRING, "Bus", isLeftOut = false))
    }

    @Test
    fun `whatever there is no room for is named`() {
        val one = BigDecimal.ONE
        val debts = listOf("Old", "New").map { PersonDebt(it, it, DebtDirection.LENT, one, "USD", date = 1, createdAt = 1, updatedAt = 1) }
        val circles = listOf("Old", "New").map {
            SavingsCircle(it, it, "USD", one, RecurrenceFrequency.MONTHLY, startDay = 1, rounds = 3, createdAt = 1, updatedAt = 1)
        }
        val loans = listOf("Old", "New").map {
            Loan(it, it, currency = "USD", owedAtStart = one, startedOn = 1, firstDueDay = 1, kind = LoanKind.NO_INTEREST, payment = one, createdAt = 1, updatedAt = 1)
        }
        val belongings = listOf("Old", "New").map { Belonging(it, it, BelongingKind.GOLD, "USD", createdAt = 1, updatedAt = 1) }

        // One more than there is room for. The first one is the oldest
        fun <T> few(make: (String, String, Long) -> T) = List(10_001) { make("$it", if (it == 0) "Old" else "New", if (it == 0) 1L else 2L) }
        fun <T> many(make: (String, String, Long) -> T) = List(200_001) { make("$it", if (it == 0) "Old" else "New", if (it == 0) 1L else 2L) }
        val cases = listOf<Triple<RecordKind, String, () -> BackupData>>(
            Triple(RecordKind.DEBT, "Old") { empty.copy(personDebts = debts, debtPayments = many { id, of, time -> DebtPayment(id, of, one, date = time, createdAt = 1) }) },
            Triple(RecordKind.CIRCLE, "Old") { empty.copy(circles = circles, circleMembers = many { id, of, time -> CircleMember(id, of, "Kim", createdAt = time) }) },
            Triple(RecordKind.CIRCLE, "Old") {
                empty.copy(circles = circles, circlePayments = many { id, of, time -> CirclePayment(id, of, "m", 1, CirclePaymentDirection.PAID_IN, one, day = time, createdAt = 1) })
            },
            Triple(RecordKind.LOAN, "Old") { empty.copy(loans = loans, loanPayments = many { id, of, time -> LoanPayment(id, of, day = time, principal = one, createdAt = 1) }) },
            Triple(RecordKind.BELONGING, "Old") {
                empty.copy(belongings = belongings, belongingValues = many { id, of, time -> BelongingValue(id, of, day = time, value = one, createdAt = 1) })
            },
            Triple(RecordKind.CURRENCY, "0") { empty.copy(currencies = few { id, name, time -> Currency(id, name, "$", createdAt = 1, updatedAt = time) }) },
            Triple(RecordKind.BUDGET, "") { empty.copy(budgets = few { id, _, time -> Budget(id, id, one, "USD", createdAt = 1, updatedAt = time) }) },
            Triple(RecordKind.DEBIT_CARD, "Old") { empty.copy(debitCards = few { id, name, time -> DebitCard(id, "w", name, null, createdAt = 1, updatedAt = time) }) },
            Triple(RecordKind.CIRCLE, "Old") { empty.copy(circles = few { id, name, time -> circles[0].copy(id = id, name = name, updatedAt = time) }) },
            Triple(RecordKind.LOAN, "Old") { empty.copy(loans = few { id, name, time -> loans[0].copy(id = id, name = name, updatedAt = time) }) },
            Triple(RecordKind.BELONGING, "Old") { empty.copy(belongings = few { id, name, time -> belongings[0].copy(id = id, name = name, updatedAt = time) }) },
            Triple(RecordKind.RECURRING, "Old") { empty.copy(recurring = few { id, name, time -> rule.copy(id = id, description = name, updatedAt = time) }) }
        )
        cases.forEachIndexed { index, (kind, name, make) ->
            val mended = make().mended()
            mended.requireWithinLimits()
            assertWithMessage("Case $index, $kind").that(mended.flaws).containsExactly(BackupFlaw(kind, name, isLeftOut = true))
        }
    }
}

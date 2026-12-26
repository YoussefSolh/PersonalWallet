package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.TransactionAmount
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

class CardBillsTest {

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    private fun day(date: String): Long = LocalDate.parse(date).toEpochDay()
    private fun date(day: Long?): String? = day?.let { LocalDate.ofEpochDay(it).toString() }

    private fun card(statement: Int? = 5, due: Int? = 20, start: String = "0", since: String = "2026-01-01T12:00") = Wallet(
        id = "card", name = "Card", balance = BigDecimal.ZERO, openingBalance = BigDecimal(start), kind = WalletKind.CARD,
        statementDay = statement, dueDay = due, createdAt = time.at(since)
    )

    private fun change(date: String, amount: String) = CardChange(day(date), BigDecimal(amount))

    /** Such as "2026-03-05 to 2026-03-20: 80.00 open of 100.00". */
    private fun CardBill.text() = "${date(closingDay)} to ${date(dueDay)}: ${open.toPlainString()} open of ${spent.toPlainString()}"

    private fun Wallet.on(today: String, vararg changes: CardChange) = CardBills.of(this, changes.toList(), day(today))
    private fun Wallet.bills(today: String, vararg changes: CardChange) = on(today, *changes).bills.map { it.text() }

    // The days

    @Test
    fun `what is bought on the statement day is on the bill of that day`() {
        val calendar = CardCalendar(statementDay = 5, dueDay = 20)
        assertThat(date(calendar.closingOf(day("2026-03-04")))).isEqualTo("2026-03-05")
        assertThat(date(calendar.closingOf(day("2026-03-05")))).isEqualTo("2026-03-05")
        assertThat(date(calendar.closingOf(day("2026-03-06")))).isEqualTo("2026-04-05")
        assertThat(date(calendar.closingOf(day("2026-12-06")))).isEqualTo("2027-01-05")
    }

    @Test
    fun `days that a month does not have are its last one`() {
        val calendar = CardCalendar(statementDay = 31, dueDay = 30)
        assertThat(date(calendar.closingOf(day("2026-02-10")))).isEqualTo("2026-02-28")
        assertThat(date(calendar.closingOf(day("2026-03-01")))).isEqualTo("2026-03-31")
        assertThat(date(calendar.closingOf(day("2028-02-29")))).isEqualTo("2028-02-29")
        // It goes back to the 31st after February
        assertThat(date(calendar.closingBefore(day("2026-02-28")))).isEqualTo("2026-01-31")
        assertThat(date(calendar.closingBefore(day("2026-03-31")))).isEqualTo("2026-02-28")
        // The 30th comes before the 31st, so it is that of the next month
        assertThat(date(calendar.dueOf(day("2026-01-31")))).isEqualTo("2026-02-28")
        assertThat(date(calendar.dueOf(day("2026-02-28")))).isEqualTo("2026-03-30")
    }

    @Test
    fun `a due day after the statement day is in the same month, any other in the next`() {
        fun due(statement: Int, due: Int, closing: String) = date(CardCalendar(statement, due).dueOf(day(closing)))
        assertThat(due(5, 20, "2026-03-05")).isEqualTo("2026-03-20")
        assertThat(due(25, 10, "2026-03-25")).isEqualTo("2026-04-10")
        assertThat(due(25, 10, "2026-12-25")).isEqualTo("2027-01-10")
        assertThat(due(5, 5, "2026-03-05")).isEqualTo("2026-04-05")
        assertThat(due(28, 31, "2026-02-28")).isEqualTo("2026-02-28")
        assertThat(CardCalendar(5, null).dueOf(day("2026-03-05"))).isNull()
    }

    @Test
    fun `the bills of any card follow each other without a gap, and none is due before it is made`() {
        for (statement in 1..31) for (due in 1..31) {
            val calendar = CardCalendar(statement, due)
            var closing = calendar.closingOf(day("2027-01-01"))
            repeat(16) {
                val next = calendar.closingOf(closing + 1)
                val month = YearMonth.from(LocalDate.ofEpochDay(next))
                assertThat(LocalDate.ofEpochDay(next)).isEqualTo(month.atDay(minOf(statement, month.lengthOfMonth())))
                assertThat(calendar.closingBefore(next)).isEqualTo(closing)
                assertWithMessage("$statement $due").that(calendar.dueOf(next)!!).isAtLeast(next)
                assertThat(calendar.dueOf(next)!! - next).isAtMost(31)
                closing = next
            }
        }
    }

    // The bills

    @Test
    fun `each bill has what was bought in its days`() {
        val standing = card().on(
            "2026-03-10", change("2026-02-06", "-30.00"), change("2026-03-05", "-70.00"), change("2026-03-06", "-12.50")
        )
        assertThat(standing.bills.map { it.text() }).containsExactly(
            "2026-03-05 to 2026-03-20: 100.00 open of 100.00", "2026-04-05 to 2026-04-20: 12.50 open of 12.50"
        ).inOrder()
        assertThat(date(standing.last!!.firstDay)).isEqualTo("2026-02-06")
        assertThat(standing.owed).isEqualTo(BigDecimal("112.50"))
        assertThat(standing.due).isEqualTo(BigDecimal("100.00"))
        assertThat(standing.toPay).isEqualTo(BigDecimal("100.00"))
        assertThat(standing.older).isEmpty()
    }

    @Test
    fun `on its last day a bill is still running`() {
        val spent = change("2026-03-01", "-10")
        assertThat(card().on("2026-03-05", spent).last).isNull()
        assertThat(card().on("2026-03-05", spent).running!!.text()).isEqualTo("2026-03-05 to 2026-03-20: 10 open of 10")
        assertThat(card().on("2026-03-06", spent).last!!.open).isEqualTo(BigDecimal("10"))
    }

    @Test
    fun `a payment counts against the oldest bill that is open`() {
        val spent = arrayOf(change("2026-01-10", "-100"), change("2026-02-10", "-50"), change("2026-03-10", "-20"))
        assertThat(card().bills("2026-03-15", *spent)).containsExactly(
            "2026-02-05 to 2026-02-20: 100 open of 100", "2026-03-05 to 2026-03-20: 50 open of 50", "2026-04-05 to 2026-04-20: 20 open of 20"
        ).inOrder()
        assertThat(card().bills("2026-03-15", *spent, change("2026-03-12", "120"))).containsExactly(
            "2026-03-05 to 2026-03-20: 30 open of 50", "2026-04-05 to 2026-04-20: 20 open of 20"
        ).inOrder()
        with(card().on("2026-03-15", *spent, change("2026-03-12", "60"))) {
            assertThat(older.map { it.open }).containsExactly(BigDecimal("40"))
            assertThat(older.single().isOverdue(today)).isTrue()
            assertThat(last!!.isOverdue(today)).isFalse()
            assertThat(due).isEqualTo(BigDecimal("90"))
        }
    }

    @Test
    fun `a bill that is paid stays the last one, and there is nothing to pay`() {
        val standing = card().on("2026-03-15", change("2026-02-10", "-50"), change("2026-03-12", "50"))
        assertThat(standing.last!!.isPaid).isTrue()
        assertThat(standing.last!!.spent).isEqualTo(BigDecimal("50"))
        assertThat(standing.toPay.signum()).isEqualTo(0)
        assertThat(standing.owed.signum()).isEqualTo(0)
    }

    @Test
    fun `what was paid too much is a credit that the next purchases use up`() {
        val paid = arrayOf(change("2026-02-10", "-50"), change("2026-03-10", "80"))
        with(card().on("2026-03-15", *paid)) {
            assertThat(credit).isEqualTo(BigDecimal("30"))
            assertThat(owed.signum()).isEqualTo(0)
            assertThat(running!!.isPaid).isTrue()
        }
        with(card().on("2026-03-15", *paid, change("2026-03-14", "-45"))) {
            assertThat(credit.signum()).isEqualTo(0)
            assertThat(running!!.text()).isEqualTo("2026-04-05 to 2026-04-20: 15 open of 45")
        }
    }

    @Test
    fun `a refund lowers what is open, also when nothing was bought since`() {
        val standing = card().on("2026-03-15", change("2026-02-10", "-50"), change("2026-03-07", "20"))
        assertThat(standing.last!!.text()).isEqualTo("2026-03-05 to 2026-03-20: 30 open of 50")
        with(card().on("2026-03-15", change("2026-03-07", "20"))) {
            assertThat(credit).isEqualTo(BigDecimal("20"))
            assertThat(last).isNull()
            assertThat(toPay.signum()).isEqualTo(0)
        }
    }

    @Test
    fun `what the card started with is a purchase of its first day`() {
        val card = card(start = "-200.00", since = "2026-03-10T09:00")
        assertThat(card.bills("2026-03-10")).containsExactly("2026-04-05 to 2026-04-20: 200.00 open of 200.00")
        assertThat(card.bills("2026-04-06", change("2026-03-20", "-1"))).containsExactly(
            "2026-04-05 to 2026-04-20: 201.00 open of 201.00", "2026-05-05 to 2026-05-20: 0 open of 0"
        ).inOrder()
        // The clock was wrong when it was added
        assertThat(card(start = "-7", since = "2027-01-01T09:00").bills("2026-03-10")).containsExactly("2026-04-05 to 2026-04-20: 7 open of 7")
        assertThat(card(start = "15").on("2026-03-10").credit).isEqualTo(BigDecimal("15"))
    }

    @Test
    fun `what the card started with is on the last bill as far as the user has said so`() {
        val card = card(start = "-200.00", since = "2026-03-10T09:00")
        assertThat(card.copy(openingOnBill = BigDecimal("150.00")).bills("2026-03-10")).containsExactly(
            "2026-03-05 to 2026-03-20: 150.00 open of 150.00", "2026-04-05 to 2026-04-20: 50.00 open of 50.00"
        ).inOrder()
        assertThat(card.copy(openingOnBill = BigDecimal("200")).on("2026-03-10").toPay).isEqualTo(BigDecimal("200"))
        // Nothing, and more than there was
        assertThat(card.copy(openingOnBill = BigDecimal.ZERO).bills("2026-03-10")).containsExactly("2026-04-05 to 2026-04-20: 200.00 open of 200.00")
        assertThat(card.copy(openingOnBill = BigDecimal("900")).on("2026-03-10").owed).isEqualTo(BigDecimal("200.00"))
        // Added on the very day of a bill, it is that one and not the one of the month before
        val sameDay = card(start = "-80", since = "2026-03-05T18:00").copy(openingOnBill = BigDecimal("80"))
        assertThat(sameDay.bills("2026-03-05")).containsExactly("2026-03-05 to 2026-03-20: 80 open of 80")
        val onThatDay = card(start = "-200", since = "2026-03-05T18:00")
        assertThat(onThatDay.copy(openingOnBill = BigDecimal("50")).bills("2026-03-06"))
            .containsExactly("2026-03-05 to 2026-03-20: 50 open of 50", "2026-04-05 to 2026-04-20: 150 open of 150").inOrder()
        for (today in listOf("2026-03-05", "2026-03-06")) {
            assertThat(onThatDay.copy(openingOnBill = BigDecimal.ZERO).on(today).due.signum()).isEqualTo(0)
            assertThat(onThatDay.copy(openingOnBill = BigDecimal.ZERO).bills(today)).contains("2026-04-05 to 2026-04-20: 200 open of 200")
        }
        // Somebody who had paid in advance is asked nothing
        assertThat(card(start = "15").copy(openingOnBill = BigDecimal.ZERO).on("2026-03-10").credit).isEqualTo(BigDecimal("15"))
        // Without the days there is no bill that it could be on
        assertThat(card(statement = null, start = "-80").copy(openingOnBill = BigDecimal("80")).on("2026-03-10").owed).isEqualTo(BigDecimal("80"))
    }

    @Test
    fun `what is written down for a later day is on the bill of that day`() {
        assertThat(card().bills("2026-03-10", change("2026-03-08", "-5"), change("2026-04-20", "-7"))).containsExactly(
            "2026-04-05 to 2026-04-20: 5 open of 5", "2026-05-05 to 2026-05-20: 7 open of 7"
        ).inOrder()
    }

    @Test
    fun `without a statement day there are no bills, only what is owed`() {
        with(card(statement = null, due = 20).on("2026-03-10", change("2026-01-10", "-60"), change("2026-02-10", "10"))) {
            assertThat(bills).isEmpty()
            assertThat(owed).isEqualTo(BigDecimal("50"))
            assertThat(toPay).isEqualTo(BigDecimal("50"))
            assertThat(last).isNull()
            assertThat(running).isNull()
        }
    }

    @Test
    fun `another statement day cuts the bills anew, and what is owed stays`() {
        val changes = arrayOf(change("2026-02-03", "-100"), change("2026-02-20", "100"), change("2026-03-10", "-50"))
        assertThat(card(statement = 5).bills("2026-03-20", *changes)).containsExactly(
            "2026-03-05 to 2026-03-20: 0 open of 0", "2026-04-05 to 2026-04-20: 50 open of 50"
        ).inOrder()
        // The payment still pays what is oldest
        assertThat(card(statement = 15).bills("2026-03-20", *changes)).containsExactly(
            "2026-03-15 to 2026-03-20: 50 open of 50", "2026-04-15 to 2026-04-20: 0 open of 0"
        ).inOrder()
    }

    @Test
    fun `the change of a transaction is what it does to the card, in the card's currency`() {
        fun transaction(type: TransactionType, amount: String, from: String?, to: String?, arrived: String? = null) = TransactionAmount(
            type, BigDecimal(amount), from, to, "USD", arrived?.let(::BigDecimal), time.at("2026-03-10T23:30"), isChecked = false
        )
        val changes = CardBills.changesOf(
            "card",
            listOf(
                transaction(TransactionType.EXPENSE, "10", from = "card", to = null),
                transaction(TransactionType.INCOME, "3", from = null, to = "card"),
                transaction(TransactionType.TRANSFER, "100", from = "bank", to = "card", arrived = "92.50"),
                transaction(TransactionType.TRANSFER, "40", from = "card", to = "cash", arrived = "38"),
                transaction(TransactionType.EXPENSE, "7", from = "bank", to = null)
            )
        )
        assertThat(changes.map { it.amount.toPlainString() }).containsExactly("-10", "3", "92.50", "-40").inOrder()
        assertThat(changes.map { it.day }.distinct()).containsExactly(day("2026-03-10"))
    }

    // Whatever happens

    /** Worked out a second time, one purchase after the other, as somebody with a pencil would. */
    @Test
    fun `for any card, what is open in the bills is what is owed, and the oldest is paid first`() {
        repeat(1_000) { seed ->
            val random = Random(seed)
            val today = day("2026-06-15") + random.nextInt(0, 60)
            val changes = List(random.nextInt(0, 25)) {
                val sign = if (random.nextInt(3) == 0) 1 else -1
                CardChange(today - random.nextInt(-20, 200), BigDecimal(sign * random.nextInt(1, 20_000)).movePointLeft(2))
            }
            val statement = random.nextInt(1, 32)
            val card = card(statement, random.nextInt(1, 32), start = random.nextInt(-300, 300).toString())
            val standing = CardBills.of(card, changes, today)
            val balance = (changes.map { it.amount } + card.openingBalance).reduce(BigDecimal::add)

            assertWithMessage("$seed").that(standing.credit - standing.owed).isEquivalentAccordingToCompareTo(balance)
            assertThat(standing.owed.signum() * standing.credit.signum()).isEqualTo(0)
            val open = standing.bills.fold(BigDecimal.ZERO) { sum, bill -> sum + bill.open }
            assertWithMessage("$seed").that(open).isEquivalentAccordingToCompareTo(standing.owed)
            assertThat(standing.bills.map { it.closingDay }).isInStrictOrder()
            // Only the oldest one that is open can be paid in part
            val unpaid = standing.bills.filter { !it.isPaid }
            unpaid.drop(1).forEach { assertWithMessage("$seed").that(it.open).isEquivalentAccordingToCompareTo(it.spent) }

            val another = CardBills.of(card.copy(statementDay = random.nextInt(1, 32)), changes, today)
            assertThat(another.owed).isEqualTo(standing.owed)
            assertThat(another.credit).isEqualTo(standing.credit)
        }
    }
}

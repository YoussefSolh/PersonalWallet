package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.withPerson
import org.junit.Test
import java.math.BigDecimal

class StatementMakerTest {

    private fun debt(
        description: String,
        amount: String,
        direction: DebtDirection = LENT,
        date: Long = 1,
        currency: String = "USD",
        dueDate: Long? = null,
        paid: List<String> = emptyList(),
        person: String = "Sam"
    ) = PersonDebtWithPayments(
        PersonDebt(
            id = "debt-$description-$date", person = person, direction = direction, amount = BigDecimal(amount), currency = currency,
            description = description, date = date, dueDate = dueDate, transactionId = "transaction-$date", createdAt = date
        ),
        paid.mapIndexed { index, part ->
            DebtPayment("payment-$index", "debt-$description-$date", BigDecimal(part), date = date + 10 + index, transactionId = "wallet-$index")
        }.asReversed()
    )

    private fun statement(
        vararg debts: PersonDebtWithPayments,
        withSettled: Boolean = false,
        withDescriptions: Boolean = true
    ) = StatementMaker.make(debts.toList().withPerson("Sam")!!, now = 1_000, withSettled, withDescriptions)

    private fun StatementPart.names() = debts.map { it.description }

    @Test
    fun `what is open is in it, the oldest first, for each direction`() {
        val statement = statement(
            debt("Lunch", "15.50", date = 8),
            debt("Tickets", "120.00", date = 3, dueDate = 90, paid = listOf("20.00", "25.00")),
            debt("Taxi", "20.00", BORROWED, date = 5),
            debt("Books", "40.00", date = 2, paid = listOf("40.00"))
        )

        assertThat(statement.person).isEqualTo("Sam")
        assertThat(statement.date).isEqualTo(1_000)
        assertThat(statement.lent.names()).containsExactly("Tickets", "Lunch").inOrder()
        assertThat(statement.borrowed.names()).containsExactly("Taxi")
        val tickets = statement.lent.debts.first()
        assertThat(tickets.dueDate).isEqualTo(90)
        assertThat(tickets.payments.map { it.date to it.amount.toPlainString() }).containsExactly(13L to "20.00", 14L to "25.00").inOrder()
        assertThat(tickets.open).isEqualTo(BigDecimal("75.00"))
        assertThat(statement.open.single().difference).isEqualTo(BigDecimal("70.50"))
    }

    @Test
    fun `settled debts are in it only when the user wants that`() {
        val debts = arrayOf(debt("Books", "40.00", date = 2, dueDate = 5, paid = listOf("40.00")), debt("Lunch", "15.50", date = 1))
        assertThat(statement(*debts).lent.names()).containsExactly("Lunch")

        val books = statement(*debts, withSettled = true).lent.debts.last()
        assertThat(books.description).isEqualTo("Books")
        assertThat(books.isSettled).isTrue()
        assertThat(books.dueDate).isNull()
    }

    @Test
    fun `when everything is paid back nothing is open`() {
        val paid = debt("Books", "40.00", paid = listOf("40.00"))
        assertThat(statement(paid).open).isEmpty()
        assertThat(statement(paid).lent.isEmpty).isTrue()
        assertThat(statement(paid, withSettled = true).lent.isEmpty).isFalse()
        assertThat(statement(paid, withSettled = true).borrowed.isEmpty).isTrue()
    }

    @Test
    fun `it knows nothing of wallets, and nothing the user leaves out`() {
        val statement = statement(debt("For Anna's present", "40.00", paid = listOf("4.00")), withDescriptions = false)
        assertThat(statement.toString()).doesNotContain("Anna")
        listOf("wallet", "transaction", "payment-", "debt-").forEach { assertThat(statement.toString()).doesNotContain(it) }
    }

    @Test
    fun `each currency stays what it is`() {
        val statement = statement(debt("Hotel", "80.00", currency = "EUR"), debt("Lunch", "15.50"))
        assertThat(statement.open.map { it.currency }).containsExactly("EUR", "USD")
    }

    @Test
    fun `a description takes one line`() {
        val long = "Rent for March\nand April,  and what was missing in February  as well"
        val description = statement(debt(long, "1.00")).lent.debts.single().description
        assertThat(description).isEqualTo("Rent for March and April, and what was…")
        assertThat(description.length).isAtMost(StatementMaker.MAX_DESCRIPTION)
        // Not half an emoji
        assertThat(statement(debt("x".repeat(38) + "\uD83C\uDFB8\uD83C\uDFB8", "1.00")).lent.names()).containsExactly("x".repeat(38) + "…")
    }

    @Test
    fun `of many payments the last ones are listed, the others are added up`() {
        val debt = statement(debt("Loan", "100.00", paid = List(10) { "${it + 1}.00" })).lent.debts.single()
        assertThat(debt.payments.map { it.amount.toInt() }).containsExactly(8, 9, 10).inOrder()
        assertThat(debt.earlierPayments).isEqualTo(7)
        assertThat(debt.earlierPaid).isEqualTo(BigDecimal("28.00"))
        assertThat(debt.open).isEqualTo(BigDecimal("45.00"))
    }

    /** As many as it takes to write the debts down, see StatementWords. */
    private fun Statement.lines() = (lent.debts + borrowed.debts).sumOf { debt ->
        1 + listOf(debt.dueDate != null, debt.earlierPayments > 0, debt.payments.isNotEmpty()).count { it } + debt.payments.size
    }

    @Test
    fun `a long history is summed up at the beginning, and the total still counts all of it`() {
        val open = List(50) { debt("open $it", "1.00", date = 100L + it, currency = if (it < 5) "EUR" else "USD") }
        val settled = List(20) { debt("paid $it", "9.00", date = 200L + it, paid = listOf("9.00")) }
        val statement = statement(*(open + settled).toTypedArray(), withSettled = true)

        assertThat(statement.lines()).isEqualTo(StatementMaker.MAX_LINES)
        assertThat(statement.lent.names().first()).isEqualTo("open 20")
        assertThat(statement.lent.names().last()).isEqualTo("open 49")
        assertThat(statement.lent.earlierOpen.associate { it.currency to it.count }).containsExactly("USD", 15, "EUR", 5)
        assertThat(statement.lent.earlierOpen.first { it.currency == "USD" }.open).isEqualTo(BigDecimal("15.00"))
        assertThat(statement.lent.earlierSettled).isEqualTo(20)
        assertThat(statement.open.first { it.currency == "USD" }.owedToUser).isEqualTo(BigDecimal("45.00"))
    }

    @Test
    fun `what is open is never pushed out by what is settled`() {
        val open = List(12) { debt("open $it", "10.00", date = 1L + it, paid = listOf("1.00")) }
        val settled = List(12) { debt("paid $it", "9.00", date = 200L + it, paid = List(9) { "1.00" }) }
        val statement = statement(*(open + settled).toTypedArray(), withSettled = true)

        // Ten debts with three lines each
        assertThat(statement.lent.names()).containsExactlyElementsIn((2..11).map { "open $it" }).inOrder()
        assertThat(statement.lent.earlierOpen.single().count).isEqualTo(2)
        assertThat(statement.lent.earlierOpen.single().open).isEqualTo(BigDecimal("18.00"))
        assertThat(statement.lent.earlierSettled).isEqualTo(12)
    }

    @Test
    fun `a due date takes a line as well`() {
        val statement = statement(*Array(20) { debt("open $it", "1.00", date = 1L + it, dueDate = 900) })
        assertThat(statement.lent.debts).hasSize(StatementMaker.MAX_LINES / 2)
        assertThat(statement.lines()).isEqualTo(StatementMaker.MAX_LINES)
    }

    @Test
    fun `a very long name is cut short`() {
        val name = "s".repeat(200)
        val person = listOf(debt("Lunch", "1.00", person = name)).withPerson(name)!!
        assertThat(StatementMaker.make(person, now = 1, withSettled = false).person).hasLength(StatementMaker.MAX_NAME)
    }
}

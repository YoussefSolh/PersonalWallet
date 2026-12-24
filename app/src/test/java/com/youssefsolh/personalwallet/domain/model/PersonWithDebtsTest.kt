package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class PersonWithDebtsTest {

    private fun debt(id: String, person: String, date: Long = 1, dueDate: Long? = null, paid: String? = null, createdAt: Long = date) =
        PersonDebtWithPayments(
            debt = PersonDebt(
                id = id, person = person, direction = DebtDirection.LENT, amount = BigDecimal("50"), currency = "USD",
                date = date, dueDate = dueDate, createdAt = createdAt
            ),
            payments = listOfNotNull(paid?.let { DebtPayment("p-$id", id, BigDecimal(it), date = date + 1) })
        )

    private fun List<PersonDebtWithPayments>.ids() = map { it.debt.id }

    @Test
    fun `each person is there once, with the name as it was typed last`() {
        val people = listOf(
            debt("a", "sam", date = 1),
            debt("b", " Sam ", date = 5),
            debt("c", "SAM", date = 3),
            debt("d", "Samira", date = 4)
        ).byPerson()

        assertThat(people.map { it.name }).containsExactly("Sam", "Samira").inOrder()
        assertThat(people.first().debts.ids()).containsExactly("a", "b", "c")
    }

    @Test
    fun `the last spelling is that of the debt entered last, not of the one with the latest day`() {
        val person = listOf(
            debt("a", "sam", date = 9, createdAt = 1),
            debt("b", "Sam", date = 2, createdAt = 2)
        ).withPerson("SAM")

        assertThat(person?.name).isEqualTo("Sam")
    }

    @Test
    fun `open debts come in the order they are paid back, settled ones after them`() {
        val person = listOf(
            debt("paid long ago", "Sam", date = 1, paid = "50"),
            debt("no date, new", "Sam", date = 8),
            debt("paid", "Sam", date = 6, paid = "50"),
            debt("due later", "Sam", date = 2, dueDate = 90),
            debt("no date, old", "Sam", date = 3, paid = "49.99"),
            debt("due first", "Sam", date = 7, dueDate = 30)
        ).withPerson("Sam")!!

        assertThat(person.open.ids()).containsExactly("due first", "due later", "no date, old", "no date, new").inOrder()
        assertThat(person.settled.ids()).containsExactly("paid", "paid long ago").inOrder()
        assertThat(person.debts.ids()).isEqualTo(person.open.ids() + person.settled.ids())
    }

    @Test
    fun `nobody has debts with someone unknown`() {
        assertThat(listOf(debt("a", "Sam")).withPerson("Samira")).isNull()
        assertThat(emptyList<PersonDebtWithPayments>().byPerson()).isEmpty()
    }
}

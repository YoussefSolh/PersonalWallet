package com.youssefsolh.personalwallet.domain.sharing

import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class DebtChangesTest {

    private fun debt(id: String, person: String, amount: String, paid: String? = null) = PersonDebtWithPayments(
        PersonDebt(id = id, person = person, direction = DebtDirection.LENT, amount = BigDecimal(amount), currency = "EUR", date = 0),
        listOfNotNull(paid?.let { DebtPayment(id = "$id paid", debtId = id, amount = BigDecimal(it), date = 0) })
    )

    private fun part(person: String, amount: String) = FriendPart(person, BigDecimal(amount))

    @Test
    fun `somebody comes, somebody goes and somebody gets another part`() {
        val anna = debt("a", "Anna", "15.00")
        val ben = debt("b", "Ben", "15.00")
        val changes = debtChanges(listOf(anna, ben), listOf(part("anna", "20.00"), part("Cem", "20.00")))
        assertEquals(listOf(KeptDebt(anna, BigDecimal("20.00"))), changes.kept)
        assertEquals(listOf(ben), changes.removed)
        assertEquals(listOf(part("Cem", "20.00")), changes.added)
        assertEquals(emptyList<PaidMore>(), changes.paidMore)
    }

    @Test
    fun `a part can become as small as what was paid back, and no smaller`() {
        val anna = debt("a", "Anna", "15.00", paid = "10.00")
        assertEquals(0, debtChanges(listOf(anna), listOf(part("Anna", "10.00"))).kept.single().amount.compareTo(BigDecimal.TEN))
        val refused = debtChanges(listOf(anna), listOf(part("Anna", "9.99")))
        assertEquals(listOf(PaidMore("Anna", BigDecimal("10.00"))), refused.paidMore)
        assertEquals(emptyList<KeptDebt>(), refused.kept)
    }

    @Test
    fun `whoever has paid back can't be taken out`() {
        val changes = debtChanges(listOf(debt("a", "Anna", "15.00", paid = "0.01")), emptyList())
        assertEquals("Anna", changes.paidMore.single().person)
        assertEquals(emptyList<PersonDebtWithPayments>(), changes.removed)
    }

    @Test
    fun `two debts with one person keep what was paid of each`() {
        val first = debt("a", "Anna", "15.00")
        val second = debt("b", "Anna", "15.00", paid = "5.00")
        val changes = debtChanges(listOf(first, second), listOf(part("Anna", "20.00")))
        assertEquals(listOf(KeptDebt(first, BigDecimal("15.00")), KeptDebt(second, BigDecimal("5.00"))), changes.kept)
        assertEquals(listOf(first), debtChanges(listOf(first, second), listOf(part("Anna", "5.00"))).removed)
    }
}

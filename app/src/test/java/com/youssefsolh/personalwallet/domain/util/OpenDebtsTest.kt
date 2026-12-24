package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.DebtDirection.BORROWED
import com.youssefsolh.personalwallet.domain.model.DebtDirection.LENT
import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import org.junit.Test
import java.math.BigDecimal

class OpenDebtsTest {

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.5"))
    private val points = Currency(code = "PTS", name = "Points", symbol = "P", exchangeRateToDefault = BigDecimal.ZERO, decimals = 0)
    private val currencies = listOf(usd, eur, points)

    private var count = 0
    private fun debt(amount: String, direction: DebtDirection = LENT, currency: String = "USD", paid: String? = null, dueDate: Long? = null): PersonDebtWithPayments {
        val id = "d${++count}"
        return PersonDebtWithPayments(
            PersonDebt(id, "Sam", direction, BigDecimal(amount), currency, date = 1, dueDate = dueDate, createdAt = 1),
            listOfNotNull(paid?.let { DebtPayment("p$count", id, BigDecimal(it), date = 2) })
        )
    }

    @Test
    fun `each currency and each direction is added up by itself, without what is paid back`() {
        val balances = listOf(
            debt("50.00", paid = "20.00"),
            debt("5.00", BORROWED),
            debt("10.00", currency = "EUR", dueDate = 5),
            debt("70.00", paid = "70.00"),
            debt("7", currency = "PTS", paid = "7"),
            debt("1.50")
        ).openBalances()

        // What is due first comes first
        assertThat(balances.map { it.currency }).containsExactly("EUR", "USD").inOrder()
        val dollars = balances.last()
        assertThat(dollars.owedToUser).isEqualTo(BigDecimal("31.50"))
        assertThat(dollars.owedByUser).isEqualTo(BigDecimal("5.00"))
        assertThat(dollars.difference).isEqualTo(BigDecimal("26.50"))
        assertThat(dollars.isBothWays).isTrue()
        assertThat(balances.first().isBothWays).isFalse()
    }

    @Test
    fun `debts in one currency stay in it, also without an exchange rate`() {
        val total = DebtTotal.of(listOf(debt("300", currency = "PTS"), debt("120", BORROWED, "PTS")), currencies)
        assertThat(total.difference).isEqualTo(BigDecimal("180"))
        assertThat(total.unit).isEqualTo(points.unit)
        assertThat(total.convertedTo).isNull()
        assertThat(total.withoutRate).isEmpty()
        assertThat(total.isUnknown).isFalse()
    }

    @Test
    fun `several currencies are added up in the default one, and what has no rate is named`() {
        val total = DebtTotal.of(
            listOf(debt("50.00"), debt("10.00", currency = "EUR"), debt("5.00", BORROWED, "EUR"), debt("300", currency = "PTS")),
            currencies
        )
        assertThat(total.owedToUser).isEqualTo(BigDecimal("70.00"))
        assertThat(total.owedByUser).isEqualTo(BigDecimal("10.00"))
        assertThat(total.unit).isEqualTo(usd.unit)
        assertThat(total.convertedTo).isEqualTo("USD")
        assertThat(total.withoutRate).containsExactly("PTS")
        assertThat(total.isUnknown).isFalse()
    }

    @Test
    fun `without any rate there is no sum at all, instead of a zero that looks like one`() {
        val unknown = Currency(code = "XYZ", name = "Old money", symbol = "X", exchangeRateToDefault = BigDecimal.ZERO)
        val total = DebtTotal.of(listOf(debt("300", currency = "PTS"), debt("4", currency = "XYZ")), currencies + unknown)
        assertThat(total.isUnknown).isTrue()
        assertThat(total.withoutRate).containsExactly("PTS", "XYZ").inOrder()
    }

    @Test
    fun `the total of a list is in the default currency`() {
        val total = DebtTotal.inDefaultCurrency(listOf(debt("10.00", currency = "EUR")), currencies)
        assertThat(total.owedToUser).isEqualTo(BigDecimal("20.00"))
        assertThat(total.convertedTo).isEqualTo("USD")
        // Only dollars: nothing was converted
        assertThat(DebtTotal.inDefaultCurrency(listOf(debt("10.00")), currencies).convertedTo).isNull()
    }

    @Test
    fun `a currency is converted as a whole, so that no cents get lost`() {
        val third = Currency(code = "THR", name = "Third", symbol = "T", exchangeRateToDefault = BigDecimal("3"))
        val total = DebtTotal.inDefaultCurrency(List(3) { debt("1.00", currency = "THR") }, listOf(usd, third))
        assertThat(total.owedToUser).isEqualTo(BigDecimal("1.00"))
    }

    @Test
    fun `the same in both directions is a difference of zero`() {
        val total = DebtTotal.of(listOf(debt("20.00"), debt("20", BORROWED)), currencies)
        assertThat(total.difference.signum()).isEqualTo(0)
        assertThat(total.isBothWays).isTrue()
    }

    @Test
    fun `before there are currencies nothing is counted and nothing fails`() {
        val total = DebtTotal.inDefaultCurrency(listOf(debt("20.00")), emptyList())
        assertThat(total.owedToUser.signum()).isEqualTo(0)
        assertThat(total.withoutRate).containsExactly("USD")
        // A currency that was deleted since is known by its code
        assertThat(DebtTotal.of(listOf(debt("20.00")), emptyList()).unit.symbol).isEqualTo("USD")
        assertThat(DebtTotal.of(emptyList(), currencies).isUnknown).isFalse()
    }
}

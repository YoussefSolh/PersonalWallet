package com.youssefsolh.personalwallet.domain.worth

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test

class WorthCalculatorTest {

    private val today = day("2026-04-15")
    private val currencies = listOf(
        Currency("USD", "Dollar", "$", isDefault = true),
        Currency("EUR", "Euro", "€", exchangeRateToDefault = BigDecimal("0.5")),
        Currency("XAF", "Franc", "F", exchangeRateToDefault = BigDecimal.ZERO)
    )

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    private fun holding(id: String, kind: WorthKind, amount: String, vararg changes: Pair<String, String>, currency: String = "USD") =
        Holding(id, id, kind, currency, BigDecimal(amount), changes.map { (date, change) -> WorthChange(day(date), BigDecimal(change)) })

    private fun worth(vararg holdings: Holding) = WorthCalculator.of(holdings.toList(), currencies, today)

    private fun Worth.lineText() = line.map { "${LocalDate.ofEpochDay(it.day)} ${it.amount.stripTrailingZeros().toPlainString()}" }

    @Test
    fun `what is owed is taken off what is there`() {
        val worth = worth(
            holding("cash", WorthKind.WALLET, "100"), holding("car", WorthKind.BELONGING, "5000"),
            holding("card", WorthKind.CARD, "-300"), holding("loan", WorthKind.LOAN, "-2000"), holding("empty", WorthKind.WALLET, "0")
        )
        assertThat(worth.own.map { it.holding.id }).containsExactly("car", "cash").inOrder()
        assertThat(worth.owe.map { it.holding.id }).containsExactly("loan", "card").inOrder()
        assertThat(worth.ownSum).isEqualTo(BigDecimal(5100))
        assertThat(worth.oweSum).isEqualTo(BigDecimal(2300))
        assertThat(worth.total).isEqualTo(BigDecimal(2800))
    }

    @Test
    fun `an overdrawn account is owed, and a card that was paid too much is not`() {
        val worth = worth(holding("bank", WorthKind.WALLET, "-50"), holding("card", WorthKind.CARD, "20"))
        assertThat(worth.owe.single().holding.id).isEqualTo("bank")
        assertThat(worth.own.single().holding.id).isEqualTo("card")
        assertThat(worth.total).isEqualTo(BigDecimal(-30))
    }

    @Test
    fun `currencies count at their rate, and are named without one`() {
        val worth = worth(
            holding("euros", WorthKind.WALLET, "10", "2026-01-10" to "10", currency = "EUR"),
            holding("francs", WorthKind.WALLET, "900", "2026-01-01" to "900", currency = "XAF"),
            holding("house", WorthKind.BELONGING, "7", currency = "ZZZ")
        )
        assertThat(worth.total).isEquivalentAccordingToCompareTo(BigDecimal(20))
        assertThat(worth.withoutRate).containsExactly("XAF", "ZZZ").inOrder()
        assertThat(worth.own.map { it.inDefault == null }).containsExactly(false, true, true).inOrder()
        assertThat(worth.lineText()).containsExactly("2026-01-31 20", "2026-02-28 20", "2026-03-31 20", "2026-04-15 20").inOrder()
    }

    @Test
    fun `the line follows what is known and ends in the number`() {
        val worth = worth(
            holding("bank", WorthKind.WALLET, "1300", "2026-01-31" to "1000", "2026-03-01" to "500", "2026-04-20" to "-200"),
            holding("loan", WorthKind.LOAN, "-900", "2026-02-10" to "-1000", "2026-04-01" to "100"),
            // It is sold by now: what it was worth stays in the past
            holding("bike", WorthKind.BELONGING, "0", "2026-02-28" to "300", "2026-03-15" to "-300")
        )
        assertThat(worth.lineText()).containsExactly("2026-01-31 1000", "2026-02-28 300", "2026-03-31 500", "2026-04-15 400").inOrder()
        assertThat(worth.own.map { it.holding.id }).containsExactly("bank")
    }

    @Test
    fun `money that was borrowed makes nobody richer`() {
        val before = worth(holding("bank", WorthKind.WALLET, "100", "2026-02-01" to "100"))
        val after = worth(
            holding("bank", WorthKind.WALLET, "5100", "2026-02-01" to "100", "2026-03-01" to "5000"),
            holding("loan", WorthKind.LOAN, "-5000", "2026-03-01" to "-5000")
        )
        assertThat(after.total).isEqualTo(before.total)
        assertThat(after.lineText()).isEqualTo(before.lineText())
    }

    @Test
    fun `there is no line in the first month`() {
        assertThat(worth(holding("cash", WorthKind.WALLET, "5", "2026-04-01" to "5")).line).isEmpty()
        assertThat(worth().line).isEmpty()
        assertThat(worth().total.signum()).isEqualTo(0)
        assertThat(WorthCalculator.of(listOf(holding("cash", WorthKind.WALLET, "5", "2026-01-01" to "5")), emptyList(), today).withoutRate).containsExactly("USD")
    }

    @Test
    fun `the line has at most ten years`() {
        assertThat(worth(holding("cash", WorthKind.WALLET, "5", "1999-04-01" to "5")).line).hasSize(121)
    }
}

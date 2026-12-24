package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import org.junit.Test
import java.math.BigDecimal

class TotalBalanceTest {

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.8"))
    private val kwd = Currency(code = "KWD", name = "Dinar", symbol = "KD", exchangeRateToDefault = BigDecimal.ZERO, decimals = 3)
    private val currencies = listOf(usd, eur, kwd)

    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("10.00"), currency = "USD")
    private val trip = Wallet(id = "trip", name = "Trip", balance = BigDecimal("80.00"), currency = "EUR")
    private val dinars = Wallet(id = "dinars", name = "Dinars", balance = BigDecimal("5.000"), currency = "KWD")

    @Test
    fun `every wallet counts at its rate`() {
        assertThat(TotalBalance.of(listOf(cash, trip), currencies, usd)).isEqualTo(TotalBalance(BigDecimal("110.00")))
    }

    @Test
    fun `a wallet whose currency has no rate is left out and named, not counted one to one`() {
        val total = TotalBalance.of(listOf(cash, dinars), currencies, usd)
        assertThat(total.amount).isEqualTo(BigDecimal("10.00"))
        assertThat(total.leftOut).containsExactly(dinars)
    }

    @Test
    fun `so is one whose currency is not in the app at all`() {
        val lost = cash.copy(id = "lost", currency = "ZZZ")
        assertThat(TotalBalance.of(listOf(lost), currencies, usd).leftOut).containsExactly(lost)
    }

    @Test
    fun `savings are part of the total and also told apart`() {
        val total = TotalBalance.of(listOf(cash, trip.copy(kind = WalletKind.SAVINGS)), currencies, usd)
        assertThat(total.amount).isEqualTo(BigDecimal("110.00"))
        assertThat(total.putAside).isEqualTo(BigDecimal("100.00"))
    }

    @Test
    fun `a wallet the user does not count is in no number, with or without a rate`() {
        val business = trip.copy(isInTotal = false)
        val foreign = dinars.copy(isInTotal = false)
        val total = TotalBalance.of(listOf(cash, business, foreign), currencies, usd)
        assertThat(total.amount).isEqualTo(BigDecimal("10.00"))
        assertThat(total.notCounted).containsExactly(business, foreign)
        assertThat(total.leftOut).isEmpty()
    }

    @Test
    fun `without wallets the total is zero`() {
        assertThat(TotalBalance.of(emptyList(), currencies, usd)).isEqualTo(TotalBalance(BigDecimal.ZERO))
        assertThat(TotalBalance.of(emptyList(), emptyList(), null)).isEqualTo(TotalBalance(BigDecimal.ZERO))
    }
}

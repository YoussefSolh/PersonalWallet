package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class TransactionWithCategoryTest {

    private lateinit var savedLocale: Locale

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
    }

    private fun transaction(
        type: TransactionType,
        from: String?,
        to: String?,
        amount: String = "50.00",
        destinationAmount: String? = null,
        description: String = "Lunch",
        categoryId: String = "cat1"
    ) = Transaction(
        id = "tx",
        amount = BigDecimal(amount),
        type = type,
        description = description,
        categoryId = categoryId,
        fromWalletId = from,
        toWalletId = to,
        destinationAmount = destinationAmount?.let { BigDecimal(it) }
    )

    private fun row(transaction: Transaction, walletId: String = "wallet1", symbol: String = "$") =
        TransactionWithCategory(transaction, category = null, currentWalletId = walletId, unit = MoneyUnit(symbol))

    @Test
    fun `an expense leaves the wallet`() {
        val row = row(transaction(TransactionType.EXPENSE, from = "wallet1", to = null))
        assertThat(row.isIncoming).isFalse()
        assertThat(row.displayAmount).isEqualTo("-$50.00")
    }

    @Test
    fun `income comes into the wallet`() {
        val row = row(transaction(TransactionType.INCOME, from = null, to = "wallet1"))
        assertThat(row.isIncoming).isTrue()
        assertThat(row.displayAmount).isEqualTo("+$50.00")
    }

    @Test
    fun `a transfer out shows what left this wallet`() {
        val row = row(transaction(TransactionType.TRANSFER, from = "wallet1", to = "wallet2", destinationAmount = "46.00"))
        assertThat(row.isIncoming).isFalse()
        assertThat(row.amountInWallet).isEqualTo(BigDecimal("50.00"))
        assertThat(row.displayAmount).isEqualTo("-$50.00")
    }

    @Test
    fun `a transfer in shows what was credited in this wallet's currency`() {
        val row = row(
            transaction(TransactionType.TRANSFER, from = "wallet2", to = "wallet1", amount = "100.00", destinationAmount = "92.00"),
            symbol = "€"
        )
        assertThat(row.isIncoming).isTrue()
        assertThat(row.amountInWallet).isEqualTo(BigDecimal("92.00"))
        assertThat(row.displayAmount).isEqualTo("+€92.00")
    }

    @Test
    fun `an old transfer without a credited amount falls back to the amount sent`() {
        val row = row(transaction(TransactionType.TRANSFER, from = "wallet2", to = "wallet1"))
        assertThat(row.displayAmount).isEqualTo("+$50.00")
    }

    @Test
    fun `the user's description is kept as written`() {
        assertThat(transaction(TransactionType.EXPENSE, "wallet1", null, description = "  Lunch ").userDescription)
            .isEqualTo("Lunch")
    }

    @Test
    fun `text that older versions stored for settlements is taken out`() {
        val settlement = transaction(
            TransactionType.TRANSFER, "wallet2", "wallet1",
            description = "Debt Settlement: Lent to Sam", categoryId = SystemCategories.SETTLEMENT
        )
        assertThat(settlement.userDescription).isEqualTo("Lent to Sam")
    }

    @Test
    fun `text that older versions stored for adjustments is taken out`() {
        val adjustment = transaction(
            TransactionType.INCOME, null, "wallet1",
            description = "Balance adjustment", categoryId = SystemCategories.ADJUSTMENT_INCOME
        )
        assertThat(adjustment.userDescription).isEmpty()
    }

    @Test
    fun `the same words typed by the user on an ordinary transaction stay`() {
        val typed = transaction(TransactionType.EXPENSE, "wallet1", null, description = "Balance adjustment")
        assertThat(typed.userDescription).isEqualTo("Balance adjustment")
    }
}

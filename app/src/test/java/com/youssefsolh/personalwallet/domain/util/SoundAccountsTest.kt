package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import org.junit.Test
import java.math.BigDecimal

class SoundAccountsTest {

    private val savings = Wallet(
        id = "s", name = "Savings", balance = BigDecimal("100"), accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("2.75"),
        interestEvery = InterestPeriod.QUARTER, interestDay = 31, interestMonth = 12, interestSettledUntil = 20_500, isEveryday = false, lowBalance = BigDecimal("50"),
        cardReminders = """{"days":[3]}""", openingOnBill = BigDecimal("5")
    )
    private val bank = Wallet(id = "b", name = "Bank", balance = BigDecimal("10"))
    private val visa = DebitCard("v", walletId = "b", name = "Visa", expiry = 202811)
    private val lunch = Transaction(
        id = "t", amount = BigDecimal("5"), type = TransactionType.EXPENSE, description = "", categoryId = "expense_food",
        fromWalletId = "b", toWalletId = null, debitCardId = "v"
    )
    private val phone = RecurringTransaction(
        id = "r", amount = BigDecimal("5"), type = TransactionType.EXPENSE, description = "Phone", categoryId = "expense_bills",
        fromWalletId = "b", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = 1L, debitCardId = "v"
    )
    private val backup = BackupData(
        wallets = listOf(savings, bank), transactions = listOf(lunch), categories = emptyList(), recurring = listOf(phone), debitCards = listOf(visa)
    )

    @Test
    fun `kinds of accounts and debit cards survive a backup`() {
        val read = BackupFormat.decode(BackupFormat.encode(backup))
        assertThat(read).isEqualTo(backup)
        assertThat(read.withSoundAccounts()).isEqualTo(backup)
    }

    @Test
    fun `a debit card and its transaction are stored as they are`() {
        assertThat(visa.toEntity("u").toDomain()).isEqualTo(visa)
        assertThat(lunch.toEntity("u").toDomain()).isEqualTo(lunch)
        assertThat(phone.toEntity("u").toDomain()).isEqualTo(phone)
    }

    @Test
    fun `a restore gives new ids to cards, and everything still belongs together`() {
        var number = 0
        val fresh = backup.withFreshIds { "new ${number++}" }
        val card = fresh.debitCards.single()
        assertThat(card.id).isNotEqualTo("v")
        assertThat(card.walletId).isEqualTo(fresh.wallets.last().id)
        assertThat(fresh.transactions.single().debitCardId).isEqualTo(card.id)
        assertThat(fresh.recurring.single().debitCardId).isEqualTo(card.id)
        assertThat(fresh.withSoundAccounts()).isEqualTo(fresh)
    }

    @Test
    fun `a file can't bring rates, days and cards that can't be`() {
        val strange = savings.copy(
            interestRate = BigDecimal("-1"), interestDay = 32, interestMonth = 13, interestSettledUntil = 1_798_110_000_000, cardReminders = "x".repeat(3_000), openingOnBill = BigDecimal("-1")
        )
        val refund = lunch.copy(id = "r", type = TransactionType.INCOME, fromWalletId = null, toWalletId = "b")
        val sound = backup.copy(
            wallets = listOf(strange, bank), debitCards = listOf(visa.copy(expiry = 202813)),
            transactions = listOf(
                lunch, lunch.copy(debitCardId = "gone"), lunch.copy(fromWalletId = "s"), refund,
                refund.copy(type = TransactionType.TRANSFER, fromWalletId = "s"), refund.copy(type = TransactionType.TRANSFER, fromWalletId = "b", toWalletId = "s")
            ),
            recurring = listOf(phone, phone.copy(debitCardId = "gone"), phone.copy(fromWalletId = "s"), phone.copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "b"))
        ).withSoundAccounts()
        with(sound.wallets.first()) {
            assertThat(listOf(interestRate, interestDay, interestMonth, interestSettledUntil, cardReminders, openingOnBill).filterNotNull()).isEmpty()
            assertThat(balance).isEqualTo(BigDecimal("100"))
        }
        assertThat(sound.debitCards.single().expiry).isNull()
        assertThat(sound.transactions.map { it.debitCardId }).containsExactly("v", null, null, "v", null, "v").inOrder()
        assertThat(sound.recurring.map { it.debitCardId }).containsExactly("v", null, null, "v").inOrder()
    }
}

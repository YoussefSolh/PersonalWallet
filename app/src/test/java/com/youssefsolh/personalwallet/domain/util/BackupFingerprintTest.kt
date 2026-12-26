package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackedUpReminders
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import org.junit.Test
import java.math.BigDecimal

class BackupFingerprintTest {

    private val usd = Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true, createdAt = 1, updatedAt = 1)
    private val eur = Currency("EUR", "Euro", "€", BigDecimal("0.9"), createdAt = 1, updatedAt = 1, lastRateUpdate = 5)
    private val lunch = Transaction(
        id = "t", amount = BigDecimal("9.50"), type = TransactionType.EXPENSE, description = "Lunch", categoryId = "food",
        fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = 1, updatedAt = 1
    )
    private val backup = BackupData(
        wallets = listOf(Wallet(id = "w", name = "Cash", balance = BigDecimal("10.00"), createdAt = 1, updatedAt = 1)),
        transactions = listOf(lunch),
        categories = emptyList(),
        currencies = listOf(usd, eur),
        timestamp = 1_000
    )

    @Test
    fun `the same data gives the same, whenever it is saved`() {
        assertThat(BackupFingerprint.of(backup.copy(timestamp = 2_000))).isEqualTo(BackupFingerprint.of(backup))
    }

    @Test
    fun `rates that come from the internet every day are no change`() {
        val nextDay = eur.copy(exchangeRateToDefault = BigDecimal("0.91"), updatedAt = 9, lastRateUpdate = 9)
        assertThat(BackupFingerprint.of(backup.copy(currencies = listOf(usd, nextDay)))).isEqualTo(BackupFingerprint.of(backup))
    }

    @Test
    fun `everything the user does is a change`() {
        val before = BackupFingerprint.of(backup)
        val typed = eur.copy(isManualRate = true)
        val photo = Attachment("a", "t", "f.photo", "key", "sum", 5, createdAt = 1)
        val changes = mapOf(
            "another amount" to backup.copy(transactions = listOf(lunch.copy(amount = BigDecimal("9.51")))),
            "a deletion" to backup.copy(transactions = emptyList()),
            "a new currency" to backup.copy(currencies = listOf(usd, eur, eur.copy(code = "GBP"))),
            "another symbol" to backup.copy(currencies = listOf(usd, eur.copy(symbol = "EUR"))),
            "a rate typed by hand" to backup.copy(currencies = listOf(usd, typed)),
            "a photo" to backup.copy(attachments = listOf(photo)),
            "a reminder" to backup.copy(reminders = BackedUpReminders(bills = false))
        )
        changes.forEach { (what, after) -> assertWithMessage(what).that(BackupFingerprint.of(after)).isNotEqualTo(before) }

        val typedBefore = BackupFingerprint.of(changes.getValue("a rate typed by hand"))
        val typedAfter = backup.copy(currencies = listOf(usd, typed.copy(exchangeRateToDefault = BigDecimal("0.95"))))
        assertThat(BackupFingerprint.of(typedAfter)).isNotEqualTo(typedBefore)
    }
}

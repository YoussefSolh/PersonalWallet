package com.youssefsolh.personalwallet.testdata

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import org.junit.Test
import java.util.TimeZone

class TenYearsTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val data = TenYears(NOW, utc)

    @Test
    fun `there is as much of everything as ten years leave behind`() {
        assertThat(data.transactions).hasSize(20_000)
        assertThat(data.wallets).hasSize(8)
        assertThat(data.wallets.map { it.currency }.distinct()).hasSize(3)
        assertThat(data.wallets.count { it.kind == WalletKind.SAVINGS }).isEqualTo(2)
        assertThat(data.categories).hasSize(60)
        assertThat(data.categories.count { it.parentId != null }).isEqualTo(48)
        assertThat(data.budgets).hasSize(15)
        assertThat(data.recurring).hasSize(20)
        assertThat(data.debts).hasSize(40)
        assertThat(data.photos).hasSize(300)
        assertThat(data.transactions.maxOf { it.timestamp } - data.transactions.first().timestamp).isGreaterThan(9 * 365L * DAY)
        assertThat(data.transactions.maxOf { it.timestamp }).isAtMost(NOW)
    }

    @Test
    fun `every balance is what its history adds up to`() {
        val changes = data.transactions.changesByWallet()
        data.wallets.forEach { wallet ->
            assertThat(wallet.openingBalance + changes.getValue(wallet.id)).isEqualTo(wallet.balance)
        }
    }

    @Test
    fun `what belongs together refers to each other`() {
        val entries = data.transactions.associateBy { it.id }
        assertThat(entries).hasSize(data.transactions.size)
        assertThat(data.debts.map { it.transactionId }.filterNot { it in entries }).isEmpty()
        assertThat(data.debtPayments.map { it.transactionId }.filterNot { it in entries }).isEmpty()
        assertThat(data.photos.map { it.recordId }.filterNot { id -> id in entries || data.debts.any { it.id == id } }).isEmpty()
        val wallets = data.wallets.map { it.id }.toSet()
        assertThat(data.transactions.filterNot { listOfNotNull(it.fromWalletId, it.toWalletId).all(wallets::contains) }).isEmpty()
        assertThat(data.transactions.filter { it.type == TransactionType.TRANSFER && it.destinationAmount == null }).isEmpty()
    }

    @Test
    fun `nothing is due but the two bills that ask first`() {
        val zone = TimeZone.getDefault()
        val here = TenYears(NOW, zone)
        val due = here.recurring.filter { it.isDue(NOW) }
        assertThat(due).hasSize(2)
        assertThat(due.all { it.asksFirst }).isTrue()
    }

    @Test
    fun `the same values give the same data, and it goes into a backup`() {
        val backup = data.toBackup()
        assertThat(TenYears(NOW, utc).toBackup()).isEqualTo(backup)
        val written = BackupFormat.encode(backup)
        assertThat(BackupFormat.decode(written).transactions).isEqualTo(backup.transactions)
    }

    private companion object {
        const val NOW = 1_798_110_000_000L
        const val DAY = 24L * 60 * 60 * 1000
    }
}

package com.youssefsolh.personalwallet.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AutoBackupRuleTest {

    private val hour = 60L * 60 * 1000
    private val now = 1_773_570_600_000L
    private val daily = AutoBackupSettings(AutoBackupInterval.DAILY)

    private fun due(
        settings: AutoBackupSettings = daily,
        google: Boolean = true,
        held: Boolean = false,
        wallets: Int = 1,
        last: Long? = null
    ) = AutoBackupRule.isDue(settings, held, google, wallets, last, now)

    @Test
    fun `it runs for a Google user with wallets`() {
        assertThat(due()).isTrue()
        assertThat(due(google = false)).isFalse()
        assertThat(due(settings = AutoBackupSettings())).isFalse()
    }

    @Test
    fun `an empty app never replaces good backups`() {
        assertThat(due(wallets = 0)).isFalse()
    }

    @Test
    fun `a recent backup counts, also one made by hand`() {
        assertThat(due(last = now - 2 * hour)).isFalse()
        assertThat(due(last = now - 23 * hour)).isTrue()
        assertThat(due(settings = daily.copy(interval = AutoBackupInterval.WEEKLY), last = now - 48 * hour)).isFalse()
    }

    @Test
    fun `a clock that was set back does not stop backups`() {
        assertThat(due(last = now + 1000 * hour)).isTrue()
    }

    @Test
    fun `after data was lost, backups wait for the user`() {
        assertThat(due(held = true)).isFalse()
    }
}

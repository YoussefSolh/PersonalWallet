package com.youssefsolh.personalwallet.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AutoBackupRuleTest {

    private val hour = 60L * 60 * 1000
    private val now = 1_773_570_600_000L
    private val daily = AutoBackupSettings(AutoBackupInterval.DAILY)

    private fun due(settings: AutoBackupSettings = daily, held: Boolean = false, last: Long? = null) =
        AutoBackupRule.isDue(settings, held, last, now)

    @Test
    fun `it runs when it is turned on`() {
        assertThat(due()).isTrue()
        assertThat(due(settings = AutoBackupSettings())).isFalse()
    }

    @Test
    fun `a recent backup counts, also one made by hand`() {
        assertThat(due(last = now - 2 * hour)).isFalse()
        assertThat(due(last = now - 23 * hour)).isTrue()
        assertThat(due(settings = daily.copy(interval = AutoBackupInterval.WEEKLY), last = now - 48 * hour)).isFalse()
    }

    @Test
    fun `the app looks once a day, and a week and a month are as long as they are called`() {
        val weekly = daily.copy(interval = AutoBackupInterval.WEEKLY)
        assertThat(due(settings = weekly, last = now - 6 * 24 * hour)).isFalse()
        assertThat(due(settings = weekly, last = now - 7 * 24 * hour + hour)).isTrue()
        val monthly = daily.copy(interval = AutoBackupInterval.MONTHLY)
        assertThat(due(settings = monthly, last = now - 27 * 24 * hour)).isFalse()
        // Before the thirty days are over after which Home speaks of an old backup
        assertThat(due(settings = monthly, last = now - 28 * 24 * hour)).isTrue()
    }

    @Test
    fun `a backup is missed when the phone has had half a day more than it takes`() {
        fun isMissed(hoursAgo: Int?, settings: AutoBackupSettings = daily.copy(since = 1)) =
            AutoBackupRule.isMissed(settings, hoursAgo?.let { now - it * hour }, now)
        assertThat(isMissed(36)).isFalse()
        assertThat(isMissed(37)).isTrue()
        assertThat(isMissed(37, daily.copy(interval = AutoBackupInterval.WEEKLY))).isFalse()
        assertThat(isMissed(500, daily.copy(interval = AutoBackupInterval.OFF))).isFalse()
        // Never made: counted from when they were switched on
        assertThat(isMissed(null, daily.copy(since = now - 10 * hour))).isFalse()
        assertThat(isMissed(null, daily.copy(since = now - 40 * hour))).isTrue()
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

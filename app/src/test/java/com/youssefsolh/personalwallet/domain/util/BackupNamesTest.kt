package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BackupNamesTest {
    @Test
    fun `a phone clears away its own backups and those from before names were marked`() {
        val mine = BackupNames.create(1_767_225_600_000L, "guest_a")

        assertThat(mine).matches("wallet_backup_1767225600000_[0-9a-f]{8}\\.json")
        assertThat(BackupNames.mayBeFrom(mine, "guest_a")).isTrue()
        assertThat(BackupNames.mayBeFrom(mine, "guest_b")).isFalse()
        assertThat(BackupNames.mayBeFrom("wallet_backup_1767225600000.json", "guest_b")).isTrue()
    }
}

package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class FolderBackupNameTest {

    /** Far from UTC, and with digits of its own. */
    @get:Rule
    val time = FixedTime("Asia/Kolkata", Locale.forLanguageTag("ar-EG"))

    private val moment = time.at("2026-12-24T14:00:15") + 250
    private val name = FolderBackupName.create(moment, "guest_a", length = 48_213)

    @Test
    fun `a name tells the time in UTC, the phone and the length, and is read again`() {
        assertThat(name.toString()).matches("wallet-backup-2026-12-24T083015Z-[0-9a-f]{8}-48213\\.json")
        val read = FolderBackupName.parse(name.toString())!!
        assertThat(read).isEqualTo(name)
        assertThat(read.time).isEqualTo(moment - 250)
        assertThat(read.length).isEqualTo(48_213)
        assertThat(read.isFrom("guest_a")).isTrue()
        assertThat(read.isFrom("guest_b")).isFalse()
    }

    @Test
    fun `names sort by time`() {
        val names = listOf(0L, 1_000, 60_000, 86_400_000, 400 * 86_400_000L).map { FolderBackupName.create(moment + it, "guest_a", 5).toString() }
        assertThat(names).isInOrder()
    }

    @Test
    fun `a locked backup keeps its own extension`() {
        val locked = FolderBackupName.create(moment, "guest_a", 5, extension = "backup")
        assertThat(locked.toString()).endsWith("-5.backup")
        assertThat(FolderBackupName.parse(locked.toString())).isEqualTo(locked)
    }

    @Test
    fun `an unfinished file is no backup`() {
        assertThat(FolderBackupName.parse(name.unfinished)).isNull()
        assertThat(FolderBackupName.parseCopied(name.unfinished)).isNull()
        assertThat(FolderBackupName.parseUnfinished(name.unfinished)).isEqualTo(name)
        assertThat(FolderBackupName.parseUnfinished(name.toString())).isNull()
    }

    @Test
    fun `files of others are never taken for the app's own`() {
        val others = listOf(
            "", "notes.json", "personal-wallet-2026-12-24.json", "wallet-backup.json", "wallet-backup-photos",
            "wallet_backup_1767225600000_1a2b3c4d.json", "my-$name", "$name.txt", name.toString().replace(".json", " (1).json"),
            name.toString().replace("2026-12-24", "2026-13-24"), name.toString().uppercase()
        )
        others.forEach { assertWithMessage(it).that(FolderBackupName.parse(it)).isNull() }
    }

    @Test
    fun `a backup that somebody has copied can still be restored`() {
        val copies = listOf("$name".replace(".json", " (1).json"), "$name".replace(".json", "(2).json"), "Copy of $name", "$name".replace(".json", " - Copy.json"))
        copies.forEach { copy ->
            val read = FolderBackupName.parseCopied(copy)
            assertWithMessage(copy).that(read?.time).isEqualTo(name.time)
            assertWithMessage(copy).that(read?.length).isEqualTo(48_213)
        }
    }
}

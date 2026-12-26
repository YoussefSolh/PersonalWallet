package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackedUpReminders
import com.youssefsolh.personalwallet.domain.model.CardReminderPlan
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** The settings of the reminders go along with a backup, and come back when its restore is undone. */
@RunWith(RobolectricTestRunner::class)
class RestoredRemindersTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app by lazy { AppWithoutScreens(folder.newFolder()) }
    private val changed = ReminderSettings(bills = false, card = CardReminderPlan(isOn = false), evening = true, morningTime = 7 * 60)

    @After
    fun tearDown() = app.close()

    private suspend fun AppWithoutScreens.begin() {
        addCurrency(Currency("USD", "US Dollar", "$")).getOrThrow()
        createWallet("Cash", BigDecimal.TEN, "USD")
    }

    private suspend fun settings() = app.reminders.settings.first()

    @Test
    fun `they come back on a new phone`() = runBlocking<Unit> {
        app.begin()
        app.reminders.update { changed }
        val backup = app.backups.createBackup().getOrThrow()
        AppWithoutScreens(folder.newFolder(), "new_phone").use { phone ->
            phone.backups.restoreBackup(backup).getOrThrow()
            assertThat(phone.reminders.settings.first()).isEqualTo(changed)
        }
    }

    @Test
    fun `a backup without them changes nothing, and neither does undoing its restore`() = runBlocking<Unit> {
        app.begin()
        val old = app.backups.createBackup().getOrThrow().copy(version = "6", reminders = null)
        app.reminders.update { changed }
        app.backups.restoreBackup(old).getOrThrow()
        assertThat(settings()).isEqualTo(changed)
        app.reminders.update { it.copy(debts = false) }
        app.backups.undoRestore().getOrThrow()
        assertThat(settings()).isEqualTo(changed.copy(debts = false))
    }

    @Test
    fun `undoing brings back those from before, one restore after the other`() = runBlocking<Unit> {
        app.begin()
        val backup = app.backups.createBackup().getOrThrow()
        fun backupWith(settings: ReminderSettings) = backup.copy(reminders = BackedUpReminders.of(settings))
        val second = ReminderSettings(debts = false)

        app.backups.restoreBackup(backupWith(changed)).getOrThrow()
        app.backups.restoreBackup(backup.copy(reminders = null)).getOrThrow()
        app.backups.restoreBackup(backupWith(second)).getOrThrow()
        assertThat(settings()).isEqualTo(second)

        app.backups.undoRestore().getOrThrow()
        assertThat(settings()).isEqualTo(changed)
        app.backups.undoRestore().getOrThrow()
        assertThat(settings()).isEqualTo(changed)
        app.backups.undoRestore().getOrThrow()
        assertThat(settings()).isEqualTo(ReminderSettings())
    }

    @Test
    fun `a restore that fails leaves them alone`() = runBlocking<Unit> {
        app.begin()
        val backup = app.backups.createBackup().getOrThrow()
        val twice = backup.copy(wallets = backup.wallets, version = "99", reminders = BackedUpReminders.of(changed))
        assertThat(app.backups.restoreBackup(twice).isFailure).isTrue()
        assertThat(settings()).isEqualTo(ReminderSettings())
    }

    @Test
    fun `the data of another account is saved without them`() = runBlocking<Unit> {
        app.begin()
        assertThat(app.backups.createBackupOf("someone else").getOrThrow().reminders).isNull()
    }
}

package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import org.junit.Test

class BackedUpRemindersTest {

    private val chosen = ReminderSettings(
        bills = false, debts = false, card = CardReminderPlan(untilPaid = true, daysBefore = setOf(14, 0), kind = AlertKind.QUIET), daysBefore = 7,
        added = false, lowBalance = false, runsShort = false, evening = true, morningTime = 0, eveningTime = 1439
    )
    private val backup = BackupData(emptyList(), emptyList(), emptyList(), reminders = BackedUpReminders.of(chosen), timestamp = 1L)

    @Test
    fun `every setting comes through a backup`() {
        val read = BackupFormat.decode(BackupFormat.encode(backup))
        assertThat(read).isEqualTo(backup)
        assertThat(read.reminders!!.over(ReminderSettings())).isEqualTo(chosen)
        assertThat(BackedUpReminders.of(ReminderSettings()).over(chosen)).isEqualTo(ReminderSettings())
    }

    @Test
    fun `a backup from before has none`() {
        val old = """{"wallets":[],"transactions":[],"categories":[],"version":"6","timestamp":1}"""
        assertThat(BackupFormat.decode(old).reminders).isNull()
    }

    @Test
    fun `what is missing or can't be leaves the phone as it is`() {
        val strange = """{"wallets":[],"transactions":[],"categories":[],"version":"7","timestamp":1,
            "reminders":{"cardReminders":"x","daysBefore":400,"morningTime":-1,"eveningTime":1440,"later":true,"bills":true}}"""
        assertThat(BackupFormat.decode(strange).reminders!!.over(chosen)).isEqualTo(chosen.copy(bills = true))
    }

    @Test
    fun `a backup from before the warning says with the low balance whether it is wanted`() {
        assertThat(BackedUpReminders(lowBalance = false).over(ReminderSettings()).runsShort).isFalse()
        assertThat(BackedUpReminders(lowBalance = true).over(chosen).runsShort).isTrue()
        assertThat(BackedUpReminders(lowBalance = false, runsShort = true).over(chosen).runsShort).isTrue()
        assertThat(BackedUpReminders().over(chosen).runsShort).isFalse()
    }

    @Test
    fun `one odd setting costs nothing but itself`() {
        fun read(reminders: String) = BackupFormat.decode(
            """{"wallets":[],"transactions":[],"categories":[],"version":"7","timestamp":1,"reminders":$reminders}"""
        ).reminders?.over(chosen)

        for (odd in listOf("{}", "[]", "7", "\"off\"", "null")) assertThat(read(odd) ?: chosen).isEqualTo(chosen)
        val fields = listOf("bills" to "\"off\"", "bills" to "1", "morningTime" to "540.5", "morningTime" to "9e99", "daysBefore" to "[3]", "cardReminders" to "{}", "evening" to "null")
        for ((name, value) in fields) {
            assertThat(read("""{"$name":$value,"lowBalance":true}""")).isEqualTo(chosen.copy(lowBalance = true, runsShort = true))
        }
    }
}

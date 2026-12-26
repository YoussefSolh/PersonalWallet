package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A plan is kept as text with its card, in the database and in backups, for years. */
class CardReminderPlanTest {

    @Test
    fun `it comes back as it was`() {
        val plan = CardReminderPlan(false, NewBill.NOTIFY, setOf(14, 1), untilPaid = true, kind = AlertKind.URGENT)
        assertThat(CardReminderPlan.from(plan.toText())).isEqualTo(plan)
    }

    @Test
    fun `everything is written, so that new defaults change no plan`() {
        assertThat(CardReminderPlan().toText())
            .isEqualTo("""{"isOn":true,"newBill":"IN_APP","daysBefore":[3,0],"untilPaid":false,"kind":"NORMAL"}""")
    }

    @Test
    fun `what a later version has added is left out`() {
        val text = """{"isOn":true,"newBill":"BY_MAIL","daysBefore":[21,7,0],"kind":"LOUDEST","sound":"bell"}"""
        assertThat(CardReminderPlan.from(text)).isEqualTo(CardReminderPlan(daysBefore = setOf(7, 0)))
    }

    @Test
    fun `without a plan, or with one that nobody can read, there is none`() {
        for (text in listOf(null, "", "null", "[]", "{", """{"daysBefore":"soon"}""")) assertThat(CardReminderPlan.from(text)).isNull()
    }
}

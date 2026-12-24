package com.youssefsolh.personalwallet.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class TransactionPeriodTest {

    private val now: Long = Calendar.getInstance().apply {
        set(2026, Calendar.MARCH, 15, 14, 30, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun at(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        set(year, month, day, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun `all time has no lower bound`() {
        assertNull(TransactionPeriod.ALL.startMillis(now))
    }

    @Test
    fun `this month starts on the first at midnight`() {
        assertEquals(at(2026, Calendar.MARCH, 1), TransactionPeriod.THIS_MONTH.startMillis(now))
    }

    @Test
    fun `last 30 days includes today`() {
        assertEquals(at(2026, Calendar.FEBRUARY, 14), TransactionPeriod.LAST_30_DAYS.startMillis(now))
    }

    @Test
    fun `this year starts on january first`() {
        assertEquals(at(2026, Calendar.JANUARY, 1), TransactionPeriod.THIS_YEAR.startMillis(now))
    }
}

package com.youssefsolh.personalwallet.testutil

import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** Puts the tests of a class into a [zone] and into one region, and reads dates as people write them. */
class FixedTime(private var zone: String = "UTC", private val locale: Locale = Locale.UK) : TestWatcher() {
    private val previousZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    override fun starting(description: Description) {
        moveTo(zone)
        Locale.setDefault(locale)
    }

    override fun finished(description: Description) {
        TimeZone.setDefault(previousZone)
        Locale.setDefault(previousLocale)
    }

    fun moveTo(zone: String) {
        this.zone = zone
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    /** The moment at which the clock shows [text], such as "2026-03-31T09:00", or the start of a day, "2026-03-31". */
    fun at(text: String): Long =
        LocalDateTime.parse(if ('T' in text) text else "${text}T00:00").atZone(ZoneId.of(zone)).toInstant().toEpochMilli()
}

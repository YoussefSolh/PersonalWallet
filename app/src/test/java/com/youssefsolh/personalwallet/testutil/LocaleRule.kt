package com.youssefsolh.personalwallet.testutil

import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.util.Locale

/** Runs a test in one language and country, whatever the machine is set to. */
class LocaleRule(private val locale: Locale = Locale.US) : TestWatcher() {
    private val previous = Locale.getDefault()

    override fun starting(description: Description) = Locale.setDefault(locale)

    override fun finished(description: Description) = Locale.setDefault(previous)
}

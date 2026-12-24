package com.youssefsolh.personalwallet.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Uses the app the way people do and notes which code that takes. Android compiles this code when the app is
 * installed, instead of finding out by itself over days. docs/RELEASING.md says when to run it and how.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Before
    fun fill() = fillTheApp()

    /** Also decides what lies in the first dex file, so there is only the start in it. */
    @Test
    fun start() = rule.collect(packageName = APP, includeInStartupProfile = true) { openHome() }

    @Test
    fun usualWays() = rule.collect(packageName = APP) {
        openHome()
        scrollDown(2)
        addAnExpense()
        lookThroughTransactions()
        readReports()
        plan()
    }

    private fun MacrobenchmarkScope.addAnExpense() {
        tap("Add")
        val amount = waitFor(By.clazz("android.widget.EditText"))
        amount.text = "4.50"
        tap("Groceries")
        tap("Save")
        waitFor(By.text("Total balance"))
    }

    private fun MacrobenchmarkScope.lookThroughTransactions() {
        tap("Transactions")
        waitFor(By.text("Today"))
        scrollDown(3)
        tap("Search")
        waitFor(By.clazz("android.widget.EditText")).text = "Corner shop"
        waitFor(By.textContains("transactions"))
        tap("Close search")
    }

    private fun MacrobenchmarkScope.readReports() {
        tap("Reports")
        tap("Year")
        waitFor(By.textContains("Groceries"))
        scrollDown(2)
    }

    private fun MacrobenchmarkScope.plan() {
        tap("Planning")
        waitFor(By.text("Budgets"))
        scrollDown()
        tap("Home")
        waitFor(By.text("Total balance"))
    }
}

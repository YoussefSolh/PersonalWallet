package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class SavingsGoalTest {

    private fun goal(saved: String, target: String?, name: String = "🏖️ Holiday") = SavingsGoal(
        Wallet(
            id = "g", name = name, balance = BigDecimal(saved), kind = WalletKind.SAVINGS, goalAmount = target?.let { BigDecimal(it) }
        )
    )

    @Test
    fun `the share is rounded down, so that 100 per cent means reached`() {
        assertThat(goal("340", "1200").percent).isEqualTo(28)
        assertThat(goal("1199.99", "1200").percent).isEqualTo(99)
        assertThat(goal("1199.99", "1200").isReached).isFalse()
        assertThat(goal("1200.00", "1200").percent).isEqualTo(100)
        assertThat(goal("1200.00", "1200").isReached).isTrue()
        assertThat(goal("1300", "1200").percent).isEqualTo(108)
        assertThat(goal("1300", "1200").fraction).isEqualTo(1f)
        assertThat(goal("600", "1200").fraction).isEqualTo(0.5f)
    }

    @Test
    fun `what is missing is never less than nothing`() {
        assertThat(goal("340.50", "1200").missing).isEqualTo(BigDecimal("859.50"))
        assertThat(goal("1300", "1200").missing.signum()).isEqualTo(0)
        assertThat(goal("-20", "100").missing).isEqualTo(BigDecimal("120"))
        assertThat(goal("-20", "100").percent).isEqualTo(0)
    }

    @Test
    fun `a goal without an amount, from data made elsewhere, is never reached`() {
        for (target in listOf(null, "0", "0.00", "-5")) {
            val goal = goal("50", target)
            assertThat(goal.percent).isEqualTo(0)
            assertThat(goal.fraction).isEqualTo(0f)
            assertThat(goal.isReached).isFalse()
        }
        assertThat(goal("0", "0").isReached).isFalse()
    }

    @Test
    fun `far more than the amount can still be shown`() {
        assertThat(goal("999999999999999", "0.01").percent).isEqualTo(9_999)
    }

    @Test
    fun `the symbol and the name are kept in the name of the wallet`() {
        for (label in listOf(GoalLabel("🏖️", "Holiday"), GoalLabel("👨‍👩‍👧‍👦", "Family trip 2027"), GoalLabel("🎯", "🚗 Car"), GoalLabel("🕋", "عمرة"))) {
            assertThat(GoalLabel.of(label.text)).isEqualTo(label)
        }
        with(goal("1", "2", name = "🏖️ Holiday")) {
            assertThat(symbol).isEqualTo("🏖️")
            assertThat(name).isEqualTo("Holiday")
        }
    }

    @Test
    fun `a name without a symbol gets the usual one`() {
        for (name in listOf("Holiday", "New car", "2027 trip", "🏖️", "🏖️Holiday", "", "- x")) {
            assertThat(GoalLabel.of(name)).isEqualTo(GoalLabel(GoalLabel.DEFAULT_SYMBOL, name))
        }
    }
}

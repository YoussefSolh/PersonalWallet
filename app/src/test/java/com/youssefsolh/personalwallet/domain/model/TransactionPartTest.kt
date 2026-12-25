package com.youssefsolh.personalwallet.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode

class TransactionPartTest {

    private fun parts(vararg amounts: String) = amounts.mapIndexed { index, amount -> TransactionPart("c$index", BigDecimal(amount)) }

    private fun third(amount: BigDecimal) = amount.divide(BigDecimal(3), 2, RoundingMode.HALF_UP)

    @Test
    fun `converted parts make up what the whole is worth`() {
        // Each by itself would be 0.33, and one cent would be missing
        assertThat(parts("1.00", "1.00", "1.00").converted(::third)).containsExactly(BigDecimal("0.33"), BigDecimal("0.34"), BigDecimal("0.33")).inOrder()
        for (units in 3..200) {
            val parts = parts("0.01", "0.0$units".take(4), "${units / 7}.${units % 10}", "0.02")
            val worth = parts.converted(::third)!!
            assertThat(worth.reduce(BigDecimal::add)).isEqualTo(third(parts.map { it.amount }.reduce(BigDecimal::add)))
            assertThat(worth.all { it.signum() >= 0 }).isTrue()
        }
    }

    @Test
    fun `nothing is known without a rate`() {
        assertThat(parts("1", "2").converted { null }).isNull()
        assertThat(parts("1", "2").countedIn(setOf("c0"), BigDecimal(3)) { null }).isNull()
    }

    @Test
    fun `only the parts in the wanted categories count`() {
        val parts = parts("40.00", "15.00", "5.00")
        val whole = BigDecimal("60.00")
        assertThat(parts.countedIn(setOf("c1", "c2"), whole) { it }).isEqualTo(BigDecimal("20.00"))
        assertThat(parts.countedIn(setOf("c0", "c1", "c2"), whole) { it }).isEqualTo(whole)
        assertThat(parts.countedIn(emptySet(), whole) { it }).isEqualTo(whole)
        assertThat(emptyList<TransactionPart>().countedIn(setOf("c1"), whole) { it }).isEqualTo(whole)
    }
}

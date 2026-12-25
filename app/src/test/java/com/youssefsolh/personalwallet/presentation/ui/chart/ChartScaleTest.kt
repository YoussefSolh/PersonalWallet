package com.youssefsolh.personalwallet.presentation.ui.chart

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class ChartScaleTest {

    private fun ticks(max: String): List<String> = ChartScale.ticks(BigDecimal(max)).map { it.toPlainString() }

    @Test
    fun `lines are at round values that reach the largest amount`() {
        assertThat(ticks("1100")).containsExactly("0", "500", "1000", "1500").inOrder()
        assertThat(ticks("1000")).containsExactly("0", "250", "500", "750", "1000").inOrder()
        assertThat(ticks("20.01")).containsExactly("0", "10", "20", "30").inOrder()
        assertThat(ticks("99")).containsExactly("0", "25", "50", "75", "100").inOrder()
        assertThat(ticks("7")).containsExactly("0", "2", "4", "6", "8").inOrder()
        assertThat(ticks("4")).containsExactly("0", "1", "2", "3", "4").inOrder()
    }

    @Test
    fun `small and very large amounts get round steps too`() {
        assertThat(ticks("0.05")).containsExactly("0", "0.02", "0.04", "0.06").inOrder()
        assertThat(ticks("0.01")).containsExactly("0", "0.0025", "0.005", "0.0075", "0.01").inOrder()
        assertThat(ticks("89500000")).containsExactly("0", "25000000", "50000000", "75000000", "100000000").inOrder()
    }

    @Test
    fun `there are always three or four steps, and the last one covers the largest amount`() {
        val samples = listOf("0.03", "1", "1.01", "9.99", "10", "10.01", "12.5", "33", "250", "251", "499.99", "500.01", "1234567.89")
        for (sample in samples) {
            val max = BigDecimal(sample)
            val ticks = ChartScale.ticks(max)

            assertThat(ticks.first().signum()).isEqualTo(0)
            assertThat(ticks.size).isAnyOf(4, 5)
            assertThat(ticks.last()).isAtLeast(max)
            // Without the last step the largest amount would stick out above the axis
            assertThat(ticks[ticks.size - 2]).isLessThan(max)
        }
    }

    @Test
    fun `nothing to show still gives an axis`() {
        assertThat(ticks("0")).containsExactly("0", "1").inOrder()
        assertThat(ticks("-5")).containsExactly("0", "1").inOrder()
    }

    @Test
    fun `numbers are shortened from ten thousand up`() {
        assertThat(ChartScale.magnitudeFor(BigDecimal("9999.99"))).isEqualTo(ChartScale.Magnitude.ONES)
        assertThat(ChartScale.magnitudeFor(BigDecimal("10000"))).isEqualTo(ChartScale.Magnitude.THOUSANDS)
        assertThat(ChartScale.magnitudeFor(BigDecimal("999999"))).isEqualTo(ChartScale.Magnitude.THOUSANDS)
        assertThat(ChartScale.magnitudeFor(BigDecimal("1000000"))).isEqualTo(ChartScale.Magnitude.MILLIONS)
        assertThat(ChartScale.magnitudeFor(BigDecimal("999999999"))).isEqualTo(ChartScale.Magnitude.MILLIONS)
        assertThat(ChartScale.magnitudeFor(BigDecimal("1000000000"))).isEqualTo(ChartScale.Magnitude.BILLIONS)
    }

    @Test
    fun `a value is counted in the size the axis uses`() {
        assertThat(ChartScale.inMagnitude(BigDecimal("2500"), ChartScale.Magnitude.THOUSANDS).toPlainString()).isEqualTo("2.5")
        assertThat(ChartScale.inMagnitude(BigDecimal("10000"), ChartScale.Magnitude.THOUSANDS).toPlainString()).isEqualTo("10")
        assertThat(ChartScale.inMagnitude(BigDecimal("250000"), ChartScale.Magnitude.MILLIONS).toPlainString()).isEqualTo("0.25")
        assertThat(ChartScale.inMagnitude(BigDecimal("750"), ChartScale.Magnitude.ONES).toPlainString()).isEqualTo("750")
        assertThat(ChartScale.inMagnitude(BigDecimal.ZERO, ChartScale.Magnitude.MILLIONS).toPlainString()).isEqualTo("0")
    }

    @Test
    fun `a bar's height is its share of the top of the axis`() {
        assertThat(ChartScale.fraction(BigDecimal("250"), BigDecimal("1000"))).isWithin(0.0001f).of(0.25f)
        assertThat(ChartScale.fraction(BigDecimal("1000"), BigDecimal("1000"))).isEqualTo(1f)
        assertThat(ChartScale.fraction(BigDecimal.ZERO, BigDecimal("1000"))).isEqualTo(0f)
        // Never outside the plot, whatever the data
        assertThat(ChartScale.fraction(BigDecimal("1500"), BigDecimal("1000"))).isEqualTo(1f)
        assertThat(ChartScale.fraction(BigDecimal("-3"), BigDecimal("1000"))).isEqualTo(0f)
        assertThat(ChartScale.fraction(BigDecimal("5"), BigDecimal.ZERO)).isEqualTo(0f)
    }

    @Test
    fun `an axis can go below zero, with zero as one of its lines`() {
        fun ticks(min: String, max: String) = ChartScale.ticksBetween(BigDecimal(min), BigDecimal(max)).map { it.toPlainString() }
        assertThat(ticks("200", "1000")).isEqualTo(ChartScale.ticks(BigDecimal("1000")).map { it.toPlainString() })
        assertThat(ticks("-300", "1000")).containsExactly("-500", "0", "500", "1000").inOrder()
        assertThat(ticks("-70", "-10")).containsExactly("-80", "-60", "-40", "-20", "0").inOrder()
        assertThat(ticks("0", "0")).containsExactly("0", "1").inOrder()
        assertThat(ChartScale.fractionBetween(BigDecimal("250"), BigDecimal("-500"), BigDecimal("1000"))).isWithin(0.0001f).of(0.5f)
    }

    @Test
    fun `Chinese counts in ten thousands and hundred millions`() {
        fun magnitude(value: String) = ChartScale.magnitudeFor(BigDecimal(value), inTenThousands = true)
        assertThat(magnitude("9999")).isEqualTo(ChartScale.Magnitude.ONES)
        assertThat(magnitude("10000")).isEqualTo(ChartScale.Magnitude.TEN_THOUSANDS)
        assertThat(magnitude("99999999")).isEqualTo(ChartScale.Magnitude.TEN_THOUSANDS)
        assertThat(magnitude("100000000")).isEqualTo(ChartScale.Magnitude.HUNDRED_MILLIONS)
    }

    @Test
    fun `Hindi and Bengali count in lakhs and crores`() {
        fun magnitude(value: String) = ChartScale.magnitudeFor(BigDecimal(value), inLakhs = true)
        assertThat(magnitude("9999")).isEqualTo(ChartScale.Magnitude.ONES)
        assertThat(magnitude("99999")).isEqualTo(ChartScale.Magnitude.THOUSANDS)
        assertThat(magnitude("100000")).isEqualTo(ChartScale.Magnitude.LAKHS)
        assertThat(magnitude("9999999")).isEqualTo(ChartScale.Magnitude.LAKHS)
        assertThat(magnitude("10000000")).isEqualTo(ChartScale.Magnitude.CRORES)
        assertThat(ChartScale.inMagnitude(BigDecimal("1250000"), ChartScale.Magnitude.LAKHS)).isEqualTo(BigDecimal("12.5"))
    }
}

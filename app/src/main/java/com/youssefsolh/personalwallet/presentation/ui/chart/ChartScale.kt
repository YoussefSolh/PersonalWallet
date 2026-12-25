package com.youssefsolh.personalwallet.presentation.ui.chart

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** The value axis of a chart: where its lines go and how their numbers are shortened. */
object ChartScale {

    /** How the numbers along an axis are shortened. One size is used for the whole axis. */
    enum class Magnitude(val divisor: BigDecimal) {
        ONES(BigDecimal.ONE),
        THOUSANDS(BigDecimal(1_000)),
        TEN_THOUSANDS(BigDecimal(10_000)),
        LAKHS(BigDecimal(100_000)),
        MILLIONS(BigDecimal(1_000_000)),
        CRORES(BigDecimal(10_000_000)),
        HUNDRED_MILLIONS(BigDecimal(100_000_000)),
        BILLIONS(BigDecimal(1_000_000_000))
    }

    private val ROUND_STEPS = listOf(BigDecimal("1"), BigDecimal("2"), BigDecimal("2.5"), BigDecimal("5"), BigDecimal("10"))
    private val COMPACT_FROM = BigDecimal(10_000)

    /**
     * Round values to draw a line at: zero, then equal steps up to the first one that is
     * at least [max]. There are three or four steps, each 1, 2, 2.5 or 5 times a power of ten.
     */
    fun ticks(max: BigDecimal): List<BigDecimal> {
        if (max.signum() <= 0) return listOf(BigDecimal.ZERO, BigDecimal.ONE)
        val step = stepFor(max)
        val steps = max.divide(step, 0, RoundingMode.CEILING).toInt()
        return (0..steps).map { step.multiply(BigDecimal(it)).stripTrailingZeros() }
    }

    /** The same for values that can be below zero, from the lowest line to the highest. Zero is always one of them. */
    fun ticksBetween(min: BigDecimal, max: BigDecimal): List<BigDecimal> {
        val low = min.min(BigDecimal.ZERO)
        val high = max.max(BigDecimal.ZERO)
        if (low.signum() == 0) return ticks(high)
        val step = stepFor(high - low)
        val first = low.divide(step, 0, RoundingMode.FLOOR).toInt()
        val last = high.divide(step, 0, RoundingMode.CEILING).toInt()
        return (first..last).map { step.multiply(BigDecimal(it)).stripTrailingZeros() }
    }

    /** A quarter of [length], made round. */
    private fun stepFor(length: BigDecimal): BigDecimal {
        val roughStep = length.divide(BigDecimal(4), MathContext.DECIMAL64)
        // The power of ten of the rough step's first digit: 275 gives 2, 0.0125 gives -2
        val exponent = roughStep.precision() - roughStep.scale() - 1
        val leading = roughStep.scaleByPowerOfTen(-exponent)
        return ROUND_STEPS.first { leading <= it }.scaleByPowerOfTen(exponent)
    }

    /**
     * The size to count in for an axis whose largest value is [largest]: plain numbers below
     * ten thousand. Chinese has words for ten thousand and a hundred million, not for a
     * thousand times a thousand: that is what [inTenThousands] is for. In India and Bangladesh
     * people count in lakhs, a hundred thousand each, and in crores, a hundred lakhs each.
     */
    fun magnitudeFor(largest: BigDecimal, inTenThousands: Boolean = false, inLakhs: Boolean = false): Magnitude = when {
        largest < COMPACT_FROM -> Magnitude.ONES
        inTenThousands ->
            if (largest < Magnitude.HUNDRED_MILLIONS.divisor) Magnitude.TEN_THOUSANDS else Magnitude.HUNDRED_MILLIONS
        inLakhs && largest >= Magnitude.LAKHS.divisor ->
            if (largest < Magnitude.CRORES.divisor) Magnitude.LAKHS else Magnitude.CRORES
        largest < Magnitude.MILLIONS.divisor -> Magnitude.THOUSANDS
        largest < Magnitude.BILLIONS.divisor -> Magnitude.MILLIONS
        else -> Magnitude.BILLIONS
    }

    /** [value] counted in [magnitude]: 2,500 in thousands is 2.5. */
    fun inMagnitude(value: BigDecimal, magnitude: Magnitude): BigDecimal =
        value.divide(magnitude.divisor, MathContext.DECIMAL64).stripTrailingZeros()

    /** How far up an axis from [bottom] to [top] this [value] is, from 0 to 1. */
    fun fractionBetween(value: BigDecimal, bottom: BigDecimal, top: BigDecimal): Float = fraction(value - bottom, top - bottom)

    /** How far up the axis [value] is, from 0 at the bottom to 1 at [top]. */
    fun fraction(value: BigDecimal, top: BigDecimal): Float =
        if (top.signum() <= 0 || value.signum() <= 0) {
            0f
        } else {
            value.divide(top, MathContext.DECIMAL32).toFloat().coerceIn(0f, 1f)
        }
}

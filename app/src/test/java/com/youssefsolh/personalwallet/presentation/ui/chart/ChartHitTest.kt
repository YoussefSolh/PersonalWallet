package com.youssefsolh.personalwallet.presentation.ui.chart

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A chart 340 wide with 40 for the value axis leaves a plot of 300: 100 for each of 3 pairs. */
class ChartHitTest {

    private fun hit(x: Float, rtl: Boolean = false, count: Int = 3) =
        groupIndexAt(x = x, width = 340f, gutter = 40f, count = count, rtl = rtl)

    @Test
    fun `a tap selects the pair whose column it is in`() {
        assertThat(hit(40f)).isEqualTo(0)
        assertThat(hit(139.9f)).isEqualTo(0)
        assertThat(hit(140f)).isEqualTo(1)
        assertThat(hit(250f)).isEqualTo(2)
        assertThat(hit(339.9f)).isEqualTo(2)
    }

    @Test
    fun `a tap on the value axis or outside the chart selects nothing`() {
        assertThat(hit(0f)).isNull()
        assertThat(hit(39.9f)).isNull()
        assertThat(hit(340f)).isNull()
        assertThat(hit(-5f)).isNull()
        assertThat(hit(500f)).isNull()
    }

    @Test
    fun `right-to-left starts on the right, with the value axis there too`() {
        assertThat(hit(299.9f, rtl = true)).isEqualTo(0)
        assertThat(hit(200f, rtl = true)).isEqualTo(0)
        assertThat(hit(150f, rtl = true)).isEqualTo(1)
        assertThat(hit(0f, rtl = true)).isEqualTo(2)
        assertThat(hit(300f, rtl = true)).isNull()
        assertThat(hit(339f, rtl = true)).isNull()
    }

    @Test
    fun `a chart with no pairs or no room selects nothing`() {
        assertThat(hit(100f, count = 0)).isNull()
        assertThat(groupIndexAt(x = 10f, width = 30f, gutter = 40f, count = 3, rtl = false)).isNull()
    }
}

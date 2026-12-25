package com.youssefsolh.personalwallet.presentation.guide

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BubblePlaceTest {

    private val phone = IntRect(0, 0, 360, 800)
    private val sideways = IntRect(0, 0, 800, 360)
    private val sizes = BubbleSizes(wide = IntSize(336, 160), narrow = IntSize(280, 200))

    private fun place(target: IntRect, area: IntRect = phone, sizes: BubbleSizes = this.sizes) =
        bubblePlace(area, target, sizes, GAP)?.also {
            assertThat(it.overlaps(target)).isFalse()
            assertThat(area.intersect(it)).isEqualTo(it)
        }

    @Test
    fun `it stands below what it speaks of, or above it at the lower edge`() {
        assertThat(place(IntRect(0, 100, 360, 150))!!.top).isEqualTo(150 + GAP)
        assertThat(place(IntRect(0, 700, 360, 750))!!.bottom).isEqualTo(700 - GAP)
    }

    @Test
    fun `at a corner it stays in the window`() {
        assertThat(place(IntRect(312, 8, 360, 56))!!.right).isEqualTo(360)
        assertThat(place(IntRect(0, 8, 48, 56))!!.left).isEqualTo(0)
    }

    @Test
    fun `on a phone held sideways it goes to the side with room`() {
        assertThat(place(IntRect(0, 80, 300, 280), sideways)!!.left).isEqualTo(300 + GAP)
        assertThat(place(IntRect(500, 80, 800, 280), sideways)!!.right).isEqualTo(500 - GAP)
    }

    @Test
    fun `without room for both there is no place`() {
        // The keyboard has left little of a phone held sideways, and large text needs much
        assertThat(place(IntRect(0, 40, 800, 100), IntRect(0, 0, 800, 150))).isNull()
        assertThat(place(IntRect(0, 300, 360, 500), sizes = BubbleSizes(IntSize(336, 400), IntSize(280, 520)))).isNull()
    }

    private companion object {
        const val GAP = 12
    }
}

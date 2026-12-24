package com.youssefsolh.personalwallet.presentation.photos

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ZoomStateTest {

    /** An upright photo on an upright screen: as wide as the screen, with 200 pixels free above and below. */
    private val zoom = ZoomState(pictureWidth = 1800, pictureHeight = 2400).apply { place = Size(900f, 1600f) }

    /** Where a point of the picture is on the screen. [x] and [y] are counted from the middle of the picture as it is shown at first. */
    private fun onScreen(x: Float, y: Float) = Offset(450 + x * zoom.scale + zoom.offset.x, 800 + y * zoom.scale + zoom.offset.y)

    @Test
    fun `what is between the fingers stays there`() {
        zoom.zoom(2f, around = Offset(250f, 700f))
        assertThat(zoom.scale).isEqualTo(2f)
        assertThat(onScreen(-200f, -100f)).isEqualTo(Offset(250f, 700f))

        zoom.zoom(1.5f, around = Offset(250f, 700f))
        assertThat(onScreen(-200f, -100f).x).isWithin(0.1f).of(250f)
        assertThat(onScreen(-200f, -100f).y).isWithin(0.1f).of(700f)
    }

    @Test
    fun `a picture can not be pushed away from the edge`() {
        zoom.move(Offset(300f, 300f))
        assertThat(zoom.offset).isEqualTo(Offset.Zero)

        zoom.zoom(2f, around = Offset(450f, 800f))
        zoom.move(Offset(10_000f, -10_000f))
        // Twice 900 by 1200 on 900 by 1600
        assertThat(zoom.offset).isEqualTo(Offset(450f, -400f))
    }

    @Test
    fun `it gets neither smaller than the screen nor endlessly large`() {
        zoom.zoom(0.1f, around = Offset(0f, 0f))
        assertThat(zoom.scale).isEqualTo(1f)
        assertThat(zoom.isZoomed).isFalse()
        zoom.zoom(100f, around = Offset(0f, 0f))
        assertThat(zoom.scale).isEqualTo(ZoomState.MAX_SCALE)
    }

    @Test
    fun `a double tap goes in and out again`() {
        zoom.toggle(Offset(100f, 500f))
        assertThat(zoom.scale).isEqualTo(ZoomState.STEP)
        zoom.toggle(Offset(700f, 900f))
        assertThat(zoom.isZoomed).isFalse()
        assertThat(zoom.offset).isEqualTo(Offset.Zero)
    }

    @Test
    fun `when the phone is turned, the picture is not left at the side`() {
        zoom.zoom(2f, around = Offset(450f, 800f))
        zoom.move(Offset(450f, 400f))
        zoom.place = Size(1600f, 900f)
        // Now 675 by 900 before it is enlarged: 1350 by 1800
        assertThat(zoom.offset).isEqualTo(Offset(0f, 400f))
    }
}

package com.youssefsolh.personalwallet.presentation.photos

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize

/** How much a picture is enlarged, and how far it was moved. It never leaves an empty strip at its side. */
@Stable
class ZoomState(private val pictureWidth: Int, private val pictureHeight: Int) {

    /** 1 when the whole picture can be seen. */
    var scale by mutableFloatStateOf(1f)
        private set

    /** From the middle, in pixels of the screen. */
    var offset by mutableStateOf(Offset.Zero)
        private set

    val isZoomed: Boolean get() = scale > 1f

    /** The room there is for the picture. */
    var place = Size.Zero
        set(value) {
            field = value
            offset = offset.withinReach()
        }

    /** What is at the point [around] stays there. */
    fun zoom(factor: Float, around: Offset) {
        val newScale = (scale * factor).coerceIn(1f, MAX_SCALE)
        val change = newScale / scale
        scale = newScale
        offset = ((around - place.center) * (1 - change) + offset * change).withinReach()
    }

    fun move(by: Offset) {
        offset = (offset + by).withinReach()
    }

    /** Enlarges the picture at one point, or shows all of it again. */
    fun toggle(at: Offset = place.center) = if (isZoomed) zoom(1 / scale, at) else zoom(STEP, at)

    private fun Offset.withinReach(): Offset {
        val whole = minOf(place.width / pictureWidth, place.height / pictureHeight)
        val reachX = ((pictureWidth * whole * scale - place.width) / 2).coerceAtLeast(0f)
        val reachY = ((pictureHeight * whole * scale - place.height) / 2).coerceAtLeast(0f)
        return Offset(x.coerceIn(-reachX, reachX), y.coerceIn(-reachY, reachY))
    }

    companion object {
        const val MAX_SCALE = 8f

        /** For a double tap. */
        const val STEP = 3f
    }
}

/** Two fingers enlarge, one finger moves what is enlarged, and a double tap does either. A swipe over the whole picture is left to others. */
internal fun Modifier.zoomable(zoom: ZoomState): Modifier = this
    .onSizeChanged { zoom.place = it.toSize() }
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                if (zoom.isZoomed || event.changes.count { it.pressed } > 1) {
                    val middle = event.calculateCentroid(useCurrent = false)
                    if (middle.isSpecified) zoom.zoom(event.calculateZoom(), middle)
                    zoom.move(event.calculatePan())
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(zoom) { detectTapGestures(onDoubleTap = zoom::toggle) }
    .graphicsLayer {
        scaleX = zoom.scale
        scaleY = zoom.scale
        translationX = zoom.offset.x
        translationY = zoom.offset.y
    }

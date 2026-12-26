package com.youssefsolh.personalwallet.presentation.guide

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min

/** How large the bubble is, below or above what it speaks of, and beside it, where it has to be narrower. */
data class BubbleSizes(val wide: IntSize, val narrow: IntSize)

/**
 * Where the bubble stands: close to [target] and never on it. Below it if there is room, or else above it or
 * at one of its sides. Null when there is no room for both, as with large text or with the keyboard on a phone
 * that is held sideways. [area] is what neither the system nor the keyboard covers.
 */
fun bubblePlace(area: IntRect, target: IntRect, sizes: BubbleSizes, gap: Int): IntRect? {
    val wide = sizes.wide
    val narrow = sizes.narrow
    return when {
        target.bottom + gap + wide.height <= area.bottom ->
            at(alongside(target.left, target.right, wide.width, area.left, area.right), target.bottom + gap, wide)
        target.top - gap - wide.height >= area.top ->
            at(alongside(target.left, target.right, wide.width, area.left, area.right), target.top - gap - wide.height, wide)
        narrow.height > area.height -> null
        target.right + gap + narrow.width <= area.right ->
            at(target.right + gap, alongside(target.top, target.bottom, narrow.height, area.top, area.bottom), narrow)
        target.left - gap - narrow.width >= area.left ->
            at(target.left - gap - narrow.width, alongside(target.top, target.bottom, narrow.height, area.top, area.bottom), narrow)
        else -> null
    }?.takeIf { it.left >= area.left && it.right <= area.right }
}

/** The middle of what it stands beside, as far as the edges allow it. */
private fun alongside(from: Int, to: Int, length: Int, start: Int, end: Int): Int =
    max(start, min((from + to - length) / 2, end - length))

private fun at(x: Int, y: Int, size: IntSize) = IntRect(x, y, x + size.width, y + size.height)

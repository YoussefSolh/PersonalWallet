package com.youssefsolh.personalwallet.data.receipts

/** A picture without colors, line after line. 0 is black and 255 is white. */
internal class GreyPicture(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0 && pixels.size == width * height)
    }

    /** The brightness between the pixels, too. Outside of the picture it is that of the edge. */
    fun at(x: Float, y: Float): Float {
        val left = x.coerceIn(0f, width - 1f)
        val top = y.coerceIn(0f, height - 1f)
        val column = left.toInt()
        val row = top.toInt()
        val right = if (column + 1 < width) 1 else 0
        val below = if (row + 1 < height) width else 0
        val place = row * width + column
        val inX = left - column
        val inY = top - row
        return (this[place] * (1 - inX) + this[place + right] * inX) * (1 - inY) +
            (this[place + below] * (1 - inX) + this[place + below + right] * inX) * inY
    }

    operator fun get(place: Int): Int = pixels[place].toInt() and 0xFF
}

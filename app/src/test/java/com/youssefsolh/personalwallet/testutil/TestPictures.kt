package com.youssefsolh.personalwallet.testutil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Pictures for tests. They need Robolectric with real graphics. */
object TestPictures {

    /** A colour in each corner, to see how a picture was turned. */
    fun corners(width: Int, height: Int): Bitmap = Bitmap.createBitmap(
        IntArray(width * height) { i ->
            val isLeft = i % width < width / 2
            val isTop = i / width < height / 2
            when {
                isTop && isLeft -> Color.RED
                isTop -> Color.GREEN
                isLeft -> Color.BLUE
                else -> Color.YELLOW
            }
        },
        width, height, Bitmap.Config.ARGB_8888
    )

    fun plain(width: Int, height: Int, color: Int = Color.LTGRAY): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    fun jpeg(picture: Bitmap): ByteArray = file(picture, Bitmap.CompressFormat.JPEG)

    fun file(picture: Bitmap, format: Bitmap.CompressFormat): ByteArray =
        ByteArrayOutputStream().also { picture.compress(format, 95, it) }.toByteArray()

    fun read(file: ByteArray): Bitmap = BitmapFactory.decodeByteArray(file, 0, file.size)

    fun source(file: ByteArray): PictureSource = object : PictureSource {
        override fun open(): InputStream = ByteArrayInputStream(file)
    }

    /**
     * The JPEG with what cameras write next to the picture, in the format called Exif: how the phone
     * was held, its make, and the place 48° 51' north, 2° 21' east.
     */
    fun withCameraNotes(jpeg: ByteArray, orientation: Int): ByteArray {
        val notes = ByteBuffer.allocate(NOTES_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        notes.put("Exif".toByteArray()).put(0).put(0)
        val start = notes.position()
        fun entry(tag: Int, type: Int, count: Int, value: Int) =
            notes.putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(value)
        fun degrees(degrees: Int, minutes: Int) = listOf(degrees, 1, minutes, 1, 0, 1).forEach(notes::putInt)

        notes.put("II".toByteArray()).putShort(42).putInt(8)
        notes.putShort(3)
        entry(tag = 0x010F, type = TEXT, count = MAKE.length + 1, value = MAKE_AT)
        entry(tag = 0x0112, type = SHORT, count = 1, value = orientation)
        entry(tag = 0x8825, type = LONG, count = 1, value = PLACE_AT)
        notes.putInt(0)

        notes.position(start + MAKE_AT)
        notes.put(MAKE.toByteArray()).put(0)

        notes.position(start + PLACE_AT)
        notes.putShort(4)
        entry(tag = 1, type = TEXT, count = 2, value = 'N'.code)
        entry(tag = 2, type = FRACTION, count = 3, value = LATITUDE_AT)
        entry(tag = 3, type = TEXT, count = 2, value = 'E'.code)
        entry(tag = 4, type = FRACTION, count = 3, value = LATITUDE_AT + 24)
        notes.putInt(0)
        notes.position(start + LATITUDE_AT)
        degrees(48, 51)
        degrees(2, 21)

        // Right after the first two bytes of the JPEG, which say what it is
        val length = NOTES_BYTES + 2
        val mark = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte())
        return jpeg.copyOf(2) + mark + notes.array() + jpeg.copyOfRange(2, jpeg.size)
    }

    const val MAKE = "Test camera"
    private const val TEXT = 2
    private const val SHORT = 3
    private const val LONG = 4
    private const val FRACTION = 5
    private const val MAKE_AT = 64
    private const val PLACE_AT = 80
    private const val LATITUDE_AT = 140
    private const val NOTES_BYTES = 6 + LATITUDE_AT + 48
}

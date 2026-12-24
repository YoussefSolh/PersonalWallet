package com.youssefsolh.personalwallet.data.photos

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.os.Build
import androidx.core.graphics.createBitmap
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Makes a new, smaller picture out of one from the camera or the gallery. It stands upright, and
 * holds nothing but what can be seen: the place, the time and the model of the phone, which
 * cameras write into the file as well, are not carried over.
 *
 * The size was tried on receipts of 15, 30 and 45 cm in one photo each, with a program that reads
 * text. The number of pixels counts far more than the quality of the JPEG. On the longest receipt
 * 2000 pixels are not enough for the small print, and 3000 are. A photo then takes about half a
 * megabyte, a seventh of what the camera makes.
 */
internal object PictureReducer {
    /** For the usual photo. It is the area that counts, so that a long, narrow picture stays wide enough to read. */
    const val MAX_PIXELS = 3000 * 2250
    private const val QUALITY = 70

    fun reduce(picture: PictureSource): ByteArray {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        picture.open().use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0 || size.outHeight <= 0) throw unreadable()

        val scale = min(1.0, sqrt(MAX_PIXELS / (size.outWidth.toDouble() * size.outHeight)))
        // Of every so many pixels one is read, so that even 200 megapixels need little memory
        var step = Integer.highestOneBit((1 / scale).toInt())
        while (true) {
            try {
                return reduce(picture, size.outWidth * scale, size.outHeight * scale, step)
            } catch (e: OutOfMemoryError) {
                // Better less sharp than not at all
                if (step >= LARGEST_STEP) throw DomainException(DomainError.PHOTO_UNREADABLE, "There is not enough memory")
                step *= 2
            }
        }
    }

    private const val LARGEST_STEP = 64

    private fun reduce(picture: PictureSource, width: Double, height: Double, step: Int): ByteArray {
        val options = BitmapFactory.Options().apply { inSampleSize = step }
        val read = picture.open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw unreadable()
        val fits = min(1.0, read.width / width)
        val upright = read.recycledAfter {
            drawUpright(
                read,
                width = (width * fits).roundToInt().coerceAtLeast(1),
                height = (height * fits).roundToInt().coerceAtLeast(1),
                turn = picture.open().use(::turnOf)
            )
        }
        return upright.recycledAfter {
            val file = ByteArrayOutputStream()
            if (!upright.compress(Bitmap.CompressFormat.JPEG, QUALITY, file)) throw unreadable()
            file.toByteArray()
        }
    }

    /** They take tens of megabytes, too much to wait for the garbage collector. */
    private inline fun <T> Bitmap.recycledAfter(use: () -> T): T = try {
        use()
    } finally {
        recycle()
    }

    /**
     * Reads a picture made by [reduce], to be shown. For a preview it is made smaller while it is read,
     * but not below [shortSide] pixels. Null when it can't be read.
     */
    fun decode(jpeg: ByteArray, shortSide: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, size)
        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit(min(size.outWidth, size.outHeight) / shortSide).coerceAtLeast(1)
            // Before Android 9 a picture is not drawn at all when it is longer than the graphics chip allows
            if (Build.VERSION.SDK_INT < 28) while (max(size.outWidth, size.outHeight) / inSampleSize > LONGEST_DRAWN) inSampleSize *= 2
        }
        // Drawn smaller than it is, thin letters stay smooth
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)?.apply { setHasMipMap(true) }
    }

    private const val LONGEST_DRAWN = 4096

    /** [width] and [height] are what is wanted before the picture is turned. */
    private fun drawUpright(picture: Bitmap, width: Int, height: Int, turn: Matrix): Bitmap {
        val area = RectF(0f, 0f, picture.width.toFloat(), picture.height.toFloat())
        turn.preScale(width / area.width(), height / area.height())
        turn.mapRect(area)
        turn.postTranslate(-area.left, -area.top)

        val upright = createBitmap(area.width().roundToInt(), area.height().roundToInt())
        Canvas(upright).apply {
            // Behind the see-through parts of a drawing or a screenshot, which a JPEG would make black
            drawColor(Color.WHITE)
            drawBitmap(picture, turn, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return upright
    }

    /**
     * Cameras store a picture as the sensor saw it, and write down how it has to be turned.
     * Android's own class is enough for reading that one number.
     */
    @SuppressLint("ExifInterface")
    private fun turnOf(picture: InputStream): Matrix {
        val orientation = try {
            ExifInterface(picture).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (e: Exception) {
            // Not every format has such notes, and damaged ones must not keep the picture out
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> matrix.setRotate(270f)
        }
        if (orientation in MIRRORED) matrix.postScale(-1f, 1f)
        return matrix
    }

    private val MIRRORED = setOf(
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
        ExifInterface.ORIENTATION_FLIP_VERTICAL,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE
    )

    private fun unreadable() = DomainException(DomainError.PHOTO_UNREADABLE, "Not a picture Android can read")
}

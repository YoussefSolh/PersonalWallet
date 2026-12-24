package com.youssefsolh.personalwallet.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.presentation.photos.PhotoPicture
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosUiState
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

/** Photos of receipts, drawn here so that nobody's own are needed. */
object PhotoSamples {

    private fun photo(id: String) = Attachment(id, "t", "$id.photo", "key", "sum", 1L, createdAt = 1L)

    private val dinner = photo("dinner")
    private val fuel = photo("fuel")
    private val note = photo("note")
    private val damaged = photo("damaged")
    private val card = photo("card")

    val three = RecordPhotosUiState(photos = listOf(dinner, fuel, note), isLoading = false)
    val none = RecordPhotosUiState(isLoading = false)
    val full = RecordPhotosUiState(photos = listOf(dinner, fuel, note, damaged, card), isLoading = false)
    val adding = RecordPhotosUiState(photos = listOf(dinner), adding = 1, isLoading = false)
    val deleted = RecordPhotosUiState(photos = listOf(dinner, note), canUndo = true, isLoading = false)
    val failed = RecordPhotosUiState(photos = listOf(fuel), message = uiText(R.string.error_storage_full), isLoading = false)

    /** In place of decrypting the file. */
    @Composable
    fun picture(photo: Attachment): PhotoPicture = pictures[photo.id]?.let { PhotoPicture.Ready(it) } ?: PhotoPicture.Damaged

    private val pictures: Map<String, ImageBitmap> by lazy {
        mapOf(
            "dinner" to receipt(table = 0xFF6D4C41, "TRATTORIA ROMA", "2 PASTA" to "24.00", "1 SALAD" to "7.50", "2 WATER" to "6.00", "TOTAL" to "37.50"),
            "fuel" to receipt(table = 0xFF37474F, "CITY FUEL", "DIESEL 41.2 L" to "67.98", "TOTAL" to "67.98"),
            "note" to receipt(table = 0xFF2E7D32, "I OWE SAM", "CONCERT" to "50.00", "MARCH 9" to ""),
            "card" to receipt(table = 0xFF5D4037, "BOOKSHOP", "ATLAS" to "31.90", "PENCILS" to "4.20", "TOTAL" to "36.10")
        )
    }

    private fun receipt(table: Long, title: String, vararg lines: Pair<String, String>): ImageBitmap {
        val picture = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(table.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(250, 248, 240)
        canvas.drawRect(150f, 100f, 750f, 1100f, paint)

        paint.color = Color.rgb(40, 40, 40)
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = 48f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(title, 450f, 220f, paint)
        paint.textSize = 36f
        lines.forEachIndexed { index, (name, price) ->
            val y = 340f + index * 80
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(name, 190f, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(price, 710f, y, paint)
        }
        return picture.asImageBitmap()
    }
}

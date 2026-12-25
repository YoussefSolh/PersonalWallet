package com.youssefsolh.personalwallet.data.util

import android.graphics.Bitmap
import android.net.Uri
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the picture of a statement while the app that the user has sent it to may still read it.
 *
 * It lies with the exported files in the app's private cache, so no other app can read it unless the
 * user shares it. It is cleared away with them: after a day, and with all the user's data.
 */
@Singleton
class StatementPictures @Inject constructor(private val folder: ExportFolder) {

    /** Returns the address under which the other app can read the picture. */
    suspend fun save(picture: Bitmap): Result<Uri> = resultOf {
        // All have the same name. It says nothing about the person
        val file = folder.create(FILE_NAME) { out ->
            if (!picture.compress(Bitmap.CompressFormat.PNG, BEST_QUALITY, out)) throw IOException("The picture could not be written")
        }
        folder.addressOf(file)
    }

    companion object {
        const val MIME_TYPE = "image/png"
        private const val FILE_NAME = "summary.png"
        private const val BEST_QUALITY = 100
    }
}

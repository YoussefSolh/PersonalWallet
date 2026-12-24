package com.youssefsolh.personalwallet.data.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the picture of a statement while the app that the user has sent it to may still read it.
 *
 * It lies with the exported files in the app's private cache, so no other app can read it unless the
 * user shares it. It is cleared away with them: after a day, and with all the user's data.
 */
@Singleton
class StatementPictures @Inject constructor(@ApplicationContext private val context: Context) {

    /** Returns the address under which the other app can read the picture. */
    suspend fun save(picture: Bitmap): Result<Uri> = withContext(Dispatchers.IO) {
        // Each has a folder of its own, so that all have the same name. It says nothing about the person
        val folder = File(File(context.cacheDir, EXPORTS), UUID.randomUUID().toString())
        resultOf {
            if (!folder.mkdirs()) throw IOException("Could not create a folder for the picture")
            val file = File(folder, FILE_NAME)
            file.outputStream().use {
                if (!picture.compress(Bitmap.CompressFormat.PNG, BEST_QUALITY, it)) throw IOException("The picture could not be written")
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.onFailure { folder.deleteRecursively() }
    }

    companion object {
        const val MIME_TYPE = "image/png"

        /** The FileProvider knows this folder too, see file_paths.xml. */
        private const val EXPORTS = "exports"
        private const val FILE_NAME = "summary.png"
        private const val BEST_QUALITY = 100
    }
}

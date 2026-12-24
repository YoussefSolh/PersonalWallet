package com.youssefsolh.personalwallet.data.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.youssefsolh.personalwallet.domain.model.TransactionWithCategory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes a wallet's transactions to a CSV file that can be shared with another app.
 *
 * The file goes into the app's private cache and is handed out through the
 * FileProvider, so no other app can read it unless the user shares it. Exports older
 * than a day are removed on the next export.
 */
@Singleton
class CsvExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Returns a content URI for the new file. Safe to call from the main thread. */
    suspend fun export(
        rows: List<TransactionWithCategory>,
        walletName: String,
        walletCurrency: String,
        detailed: Boolean
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val directory = File(context.cacheDir, EXPORT_DIRECTORY)
            if (!directory.isDirectory && !directory.mkdirs()) {
                throw java.io.IOException("Could not create the export folder")
            }
            removeOldExports(directory)
            val file = File(directory, CsvFormat.fileName(walletName, detailed, System.currentTimeMillis()))
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                CsvFormat.write(writer, rows, walletName, walletCurrency, detailed)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    /** Deletes exports older than a day; anyone they were shared with has them by then. */
    suspend fun deleteOld() = withContext(Dispatchers.IO) { removeOldExports(File(context.cacheDir, EXPORT_DIRECTORY)) }

    fun deleteAll() {
        File(context.cacheDir, EXPORT_DIRECTORY).deleteRecursively()
    }

    private fun removeOldExports(directory: File) {
        val cutoff = System.currentTimeMillis() - KEEP_EXPORTS_MILLIS
        // A picture from StatementPictures lies in a folder of its own
        directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        // Earlier versions exported to shared storage, where files could outlive the app's data
        context.getExternalFilesDir(null)?.let { File(it, EXPORT_DIRECTORY).deleteRecursively() }
    }

    companion object {
        internal const val EXPORT_DIRECTORY = "exports"
        private const val KEEP_EXPORTS_MILLIS = 24L * 60 * 60 * 1000
    }
}

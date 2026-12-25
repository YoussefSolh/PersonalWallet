package com.youssefsolh.personalwallet.data.exporting

import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportChoice
import com.youssefsolh.personalwallet.domain.exporting.ExportEverythingUseCase
import com.youssefsolh.personalwallet.domain.exporting.ExportSummary
import com.youssefsolh.personalwallet.domain.exporting.ExportWords
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** A file with all tables, and what is in it. */
class ExportedFile(val file: File, val summary: ExportSummary)

/** Puts everything the user has into one file, see [ExportEverythingUseCase]. */
@Singleton
class TablesExporter @Inject constructor(
    private val folder: ExportFolder,
    private val exportEverything: ExportEverythingUseCase,
    // Asked for each time, because the language can change
    private val words: Provider<ExportWords>
) {
    /** [onStep] is told how much is done, from 0 to 1. Cancelled, it leaves nothing behind. */
    suspend fun export(choice: ExportChoice, onStep: (Float) -> Unit): Result<ExportedFile> = resultOf {
        val now = System.currentTimeMillis()
        val style = CsvStyle.of(Locale.getDefault(Locale.Category.FORMAT))
        lateinit var summary: ExportSummary
        val file = folder.create(fileName(now)) { out ->
            val target = ZipExportTarget(out, style, now)
            summary = exportEverything(choice, words.get(), style, target, now, onStep)
            target.finish()
        }
        ExportedFile(file, summary)
    }

    companion object {
        const val MIME_TYPE = "application/zip"

        /** The same in every language, so the files sort by date. */
        fun fileName(now: Long): String = BuildConfig.PLAIN_NAME + "-export-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now)) + ".zip"
    }
}

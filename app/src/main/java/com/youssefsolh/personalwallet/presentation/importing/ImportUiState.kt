package com.youssefsolh.personalwallet.presentation.importing

import com.youssefsolh.personalwallet.domain.importing.Alphabet
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.FileSample
import com.youssefsolh.personalwallet.domain.importing.ImportPlan
import com.youssefsolh.personalwallet.domain.importing.SourceApp
import com.youssefsolh.personalwallet.domain.importing.UndoableImport
import com.youssefsolh.personalwallet.domain.importing.UnreadableRow
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.presentation.ui.common.UiText

enum class ImportStep {
    /** Choosing a file, or undoing the last import. */
    START,

    /** Telling what is in the columns of a file. */
    COLUMNS,

    /** Seeing what would be added, and changing it. */
    PREVIEW,

    /** The categories of the preview, which can be many. */
    CATEGORIES,
    DONE
}

/** What the app is busy with. */
enum class ImportWork { READING, SAVING, UNDOING }

data class ImportUiState(
    val step: ImportStep = ImportStep.START,
    val work: ImportWork? = null,
    /** How much of the work is done, from 0 to 1. Null when nobody knows. */
    val progress: Float? = null,
    /** Why the file could not be used. */
    val failure: UiText? = null,
    val message: UiText? = null,
    val lastImport: UndoableImport? = null,
    val fileName: String = "",
    /** The currencies of the app. */
    val currencies: List<Currency> = emptyList(),
    val columns: ColumnsUiState? = null,
    val preview: PreviewUiState? = null,
    /** The user has said something about the file: what is in a column, or which wallet it means. */
    val hasAnswers: Boolean = false,
    /** How many transactions were added. */
    val addedCount: Int = 0,
    /** Some of them were shared with friends. What is still owed for them is not in the file. */
    val lacksDebts: Boolean = false
) {
    /** Whether going back means one step back, and not out of the screen. */
    val isUnderway: Boolean
        get() = work == ImportWork.SAVING || work == ImportWork.UNDOING ||
            step == ImportStep.COLUMNS || step == ImportStep.PREVIEW || step == ImportStep.CATEGORIES

    /** Whether going back would close the file and forget what the user has said about it. */
    val losesAnswers: Boolean
        get() = hasAnswers && work == null &&
            // The file of an app that is known has no step before the preview
            (step == ImportStep.COLUMNS || step == ImportStep.PREVIEW && preview?.app != null)
}

data class ColumnsUiState(
    val reading: FileReading,
    val sample: FileSample,
    /** Whether what came in and what went out have a column each. */
    val hasTwoAmounts: Boolean = false,
    /** What the user says about the letters of the file. */
    val alphabet: Alphabet? = null
) {
    /** Whether everything the app has to know is there. */
    val isComplete: Boolean get() = reading.isComplete && sample.unknownTypes.all { it in reading.typeWords }
}

data class PreviewUiState(
    val plan: ImportPlan,
    /** The app the file is from, where that is known. */
    val app: SourceApp? = null,
    /** The categories of the app that can be chosen. */
    val categories: List<Category> = emptyList(),
    /** Some of the rows that can't be added. */
    val unreadable: List<UnreadableRow> = emptyList(),
    val unreadableCount: Int = 0,
    val withDuplicates: Boolean = false,
    val withFuture: Boolean = false
)

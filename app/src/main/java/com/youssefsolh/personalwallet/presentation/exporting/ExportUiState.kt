package com.youssefsolh.personalwallet.presentation.exporting

import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.ui.common.UiText

/** The pages of the export, in their order. */
enum class ExportStep { CHOICE, WRITING, READY }

data class ExportUiState(
    val step: ExportStep = ExportStep.CHOICE,
    val period: ExportPeriod = ExportPeriod.ALL,
    /** Which days the periods stand for. Empty until that is known; the user's own dates are here once they are picked. */
    val ranges: Map<ExportPeriod, ReportBuckets.Range> = emptyMap(),
    /** What there is to choose from: the everyday wallets, then the savings goals. */
    val wallets: List<Wallet> = emptyList(),
    /** Null for all of them. */
    val chosenWalletIds: Set<String>? = null,
    /** Without any there is no question about them. */
    val hasPhotos: Boolean = false,
    val withPhotos: Boolean = false,
    /** From 0 to 1, while the file is written. */
    val progress: Float = 0f,
    val file: ReadyFile? = null,
    /** A copy of the file is on its way to the place the user has chosen. */
    val isSaving: Boolean = false,
    val message: UiText? = null
) {
    val chosenWallets: List<Wallet>? get() = chosenWalletIds?.let { ids -> wallets.filter { it.id in ids } }
}

/** A file that waits to be saved or sent. */
data class ReadyFile(
    val name: String,
    /** In bytes. */
    val size: Long,
    val transactionCount: Int,
    /** Photos that could not be opened. */
    val missingPhotoCount: Int = 0
)

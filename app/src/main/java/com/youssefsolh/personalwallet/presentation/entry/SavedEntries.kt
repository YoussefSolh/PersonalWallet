package com.youssefsolh.personalwallet.presentation.entry

import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.isSplit
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.nameText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Takes back what was just done. [act] returns whether that was still possible; if not, the user reads [failure]. */
class Undo(@param:StringRes val failure: Int = R.string.undo_failed, val act: suspend () -> Boolean)

/** A message about what was just done. With an [entry] or an [undo] it can be taken back. */
data class SavedEntryNotice(val text: UiText, val entry: SavedEntry? = null, val undo: Undo? = null)

/**
 * What was done last: an entry was saved, a bill skipped, a budget deleted. The screen it was done on
 * is often gone by the time this is read: the frame of the app shows it, wherever the user is then.
 */
@Singleton
class SavedEntries @Inject constructor() {
    private val _notice = MutableStateFlow<SavedEntryNotice?>(null)
    val notice: StateFlow<SavedEntryNotice?> = _notice.asStateFlow()

    fun announce(text: UiText, entry: SavedEntry? = null) {
        _notice.value = SavedEntryNotice(text, entry)
    }

    /**
     * For everything that is not an entry. [undo] outlives the screen, so it works with repositories
     * and use cases, never with what the screen holds.
     */
    fun announce(text: UiText, undo: Undo) {
        _notice.value = SavedEntryNotice(text, undo = undo)
    }

    /** [notice] has been shown. A newer one stays. */
    fun onShown(notice: SavedEntryNotice) = _notice.update { if (it == notice) null else it }

    /** All data was deleted: there is nothing left to tell about, or to undo. */
    fun forget() {
        _notice.value = null
    }
}

/** Such as "Saved: Coffee · $3.50 · Cash": what, how much and in which wallet, to notice a slip at once. */
fun savedEntryText(
    transaction: Transaction,
    category: Category?,
    source: Wallet?,
    destination: Wallet?,
    /** Of a transaction in several categories: those of its parts, in the same order. */
    partCategories: List<Category?> = emptyList(),
    /** Of a shared expense, which may have no wallet to tell the currency. */
    unit: MoneyUnit? = source?.unit
): UiText {
    val what = when {
        transaction.description.isNotEmpty() -> UiText.Plain(transaction.description.shortened())
        transaction.type == TransactionType.TRANSFER && destination != null ->
            uiText(R.string.transaction_transfer_to, destination.nameText)
        transaction.isSplit -> UiText.Listed(transaction.parts.zip(partCategories) { part, of -> nameOf(part.categoryId, of) }.distinct())
        else -> nameOf(transaction.categoryId, category)
    }
    val written = unit ?: MoneyUnit.ofCode(transaction.originalCurrency)
    transaction.sharedTotal?.let { total ->
        return uiText(R.string.share_saved, what, UiText.Money(total, written), UiText.Money(transaction.amount, written))
    }
    return uiText(
        R.string.entry_saved,
        what,
        UiText.Money(transaction.amount, written),
        source?.nameText ?: uiText(R.string.wallet_deleted_name)
    )
}

private fun nameOf(categoryId: String, category: Category?): UiText = builtInCategoryNameRes(categoryId)?.let { uiText(it) }
    ?: category?.let { UiText.Plain(it.name) }
    ?: uiText(R.string.category_unknown)

/** A message has room for two lines. */
private fun String.shortened(): String =
    if (length <= MOST_CHARACTERS) this else cutTo(MOST_CHARACTERS).trimEnd() + "…"

private const val MOST_CHARACTERS = 40

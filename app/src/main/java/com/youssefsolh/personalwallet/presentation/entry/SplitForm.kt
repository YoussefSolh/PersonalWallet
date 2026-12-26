package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MAX_PARTS
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sharing.inProportionTo
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.cards.offersInstalments
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import java.math.BigDecimal
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

/*
 * An income or an expense that belongs to several categories, on the form of a transaction. The parts have to make up
 * the whole amount. As long as nobody types an amount for the last one, it takes what the others leave over.
 */

/** One part as it stands on the form. */
@Serializable
data class PartInput(
    val categoryId: String? = null,
    /** As plain text, see [MoneyParser.parsePlain]. Null for what the others leave over, which only the last one can be. */
    val amount: String? = "",
    val note: String = "",
    @Transient val categoryError: UiText? = null,
    @Transient val amountError: UiText? = null
)

/** What the user can do with the parts. A part is told by its place. */
class SplitActions(
    val onSplit: () -> Unit = {},
    val onUseOneCategory: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onRemove: (place: Int) -> Unit = {},
    val onCategorySelected: (place: Int, Category) -> Unit = { _, _ -> },
    val onAmountChanged: (place: Int, String) -> Unit = { _, _ -> },
    val onNoteChanged: (place: Int, String) -> Unit = { _, _ -> },
    /** The user is about to add a category. It is meant for this part, or null when there are none. */
    val onNewCategory: (place: Int?) -> Unit = {}
) {
    /** Each of them changes the state of the form with [update]. */
    constructor(update: ((AddTransactionUiState) -> AddTransactionUiState) -> Unit) : this(
        onSplit = { update { it.split() } },
        onUseOneCategory = { update { it.inOneCategory() } },
        onAdd = { update { it.withOneMore() } },
        onRemove = { place -> update { it.without(place) } },
        onCategorySelected = { place, category -> update { it.withPartIn(place, category.id) } },
        onAmountChanged = { place, text ->
            update { state -> state.withPart(place) { it.copy(amount = MoneyParser.shorten(text), amountError = null) } }
        },
        onNoteChanged = { place, text ->
            update { state -> state.withPart(place) { it.copy(note = text.cutTo(Limits.DESCRIPTION_LENGTH)) } }
        },
        onNewCategory = { place -> update { it.copy(newCategoryFor = place) } }
    )
}

val AddTransactionUiState.isSplit: Boolean get() = parts.isNotEmpty() && type != TransactionType.TRANSFER

/** Not a transfer, not what the app has booked itself to correct a balance, and not what is paid in instalments. */
val AddTransactionUiState.canBeSplit: Boolean
    get() = type != TransactionType.TRANSFER && categoryId !in SystemCategories.ids && (instalments == null || !offersInstalments)

/** The first category is a part already, so there is nothing to split before it is chosen. */
val AddTransactionUiState.offersSplit: Boolean get() = canBeSplit && categoryId != null

/** Only the instalments stand in the way of it. */
val AddTransactionUiState.isKeptWholeByInstalments: Boolean
    get() = !canBeSplit && categoryId != null && copy(instalments = null).canBeSplit

val AddTransactionUiState.canHaveMoreParts: Boolean get() = parts.size < MAX_PARTS

// Changing them

/** What has been chosen becomes the first part, and the second one gets what is left over. */
private fun AddTransactionUiState.split(): AddTransactionUiState =
    if (isSplit || !canBeSplit) this else changed(listOf(PartInput(categoryId), PartInput(amount = null)))

private fun AddTransactionUiState.inOneCategory(): AddTransactionUiState =
    changed(emptyList()).copy(categoryId = parts.firstNotNullOfOrNull { it.categoryId })

private fun AddTransactionUiState.withOneMore(): AddTransactionUiState = if (!canHaveMoreParts) this else {
    // From now on another one is the last
    changed(parts.mapIndexed { place, part -> part.copy(amount = amountOfPart(place)) } + PartInput(amount = null))
}

private fun AddTransactionUiState.without(place: Int): AddTransactionUiState {
    val rest = parts.filterIndexed { index, _ -> index != place }
    return if (rest.size > 1) changed(rest) else copy(parts = rest).inOneCategory()
}

private fun AddTransactionUiState.withPart(place: Int, change: (PartInput) -> PartInput): AddTransactionUiState =
    changed(parts.mapIndexed { index, part -> if (index == place) change(part) else part })

internal fun AddTransactionUiState.withPartIn(place: Int, categoryId: String): AddTransactionUiState =
    withPart(place) { it.copy(categoryId = categoryId, categoryError = null) }

private fun AddTransactionUiState.changed(parts: List<PartInput>): AddTransactionUiState =
    copy(parts = parts, splitError = null, byHand = byHand.copy(category = true))

/**
 * After the whole has become another one than [before] had, because the expense is shared in another way: the parts that made
 * up that one get smaller or larger in proportion. If they did not, only the user knows what they should be.
 */
internal fun AddTransactionUiState.withPartsLike(before: AddTransactionUiState): AddTransactionUiState {
    val was = before.whole ?: return this
    val now = whole ?: return this
    if (!isSplit || !before.isSplit || was.compareTo(now) == 0 || now.signum() <= 0 || before.openAmount?.signum() != 0) return this
    val amounts = before.parts.indices.map { place ->
        (before.readPart(place, before.amountOfPart(place)) as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO
    }
    val scaled = amounts.inProportionTo(now, decimals)
    return copy(
        parts = parts.mapIndexed { place, part ->
            // The last one may go on taking what is left over
            if (part.amount.isNullOrEmpty()) part else part.copy(amount = MoneyFormatter.plain(scaled[place], decimals), amountError = null)
        },
        splitError = null
    )
}

// Adding them up

/** Of a shared expense only the user's part is for these categories. */
private val AddTransactionUiState.whole: BigDecimal? get() = spent

private fun AddTransactionUiState.readPart(place: Int, text: String): MoneyParser.Result {
    // What is stored stays what it is, also with more decimals than can be typed
    val storedHere = stored?.takeIf { amountHere(it) != null }?.parts.orEmpty().map { it.amount }
    val decimals = this.decimals
    val unchanged = (listOfNotNull(storedHere.getOrNull(place)) + storedHere).firstOrNull { MoneyFormatter.plain(it, decimals) == text }
    return readAmount(text, decimals, unchanged)
}

/** What the parts with an amount of their own leave of the whole. Below zero when they are too much, null as long as there is no whole. */
private val AddTransactionUiState.leftOver: BigDecimal?
    get() = whole?.let { whole ->
        parts.foldIndexed(whole) { place, rest, part ->
            rest - ((part.amount?.let { readPart(place, it) } as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO)
        }
    }

/** The text in the field of a part: what was typed, or what the others leave over. */
fun AddTransactionUiState.amountOfPart(place: Int): String =
    parts[place].amount ?: leftOver?.takeIf { it.signum() > 0 }?.let { MoneyFormatter.plain(it, decimals) }.orEmpty()

/** What is still to be assigned, or below zero what is too much. Null as long as there is no whole. */
val AddTransactionUiState.openAmount: BigDecimal?
    get() = leftOver?.let { rest -> if (rest.signum() > 0 && parts.any { it.amount == null }) BigDecimal.ZERO else rest }

/** What the line above the parts says about [openAmount]. The amounts come of what is on the form, so there is nothing to hide. */
internal fun AddTransactionUiState.openAmountText(): UiText? {
    val open = openAmount ?: return null
    val amount = UiText.Plain(formatOpenly(open.abs(), unit ?: MoneyUnit(symbol = "")))
    return when (open.signum()) {
        0 -> uiText(R.string.split_done)
        1 -> uiText(R.string.split_open, amount)
        else -> uiText(R.string.split_too_much, amount)
    }
}

/** Parts that nothing was entered for are left away. The others need a category and an amount, and have to make up the whole. */
internal fun AddTransactionUiState.checkParts(): AddTransactionUiState {
    if (!isSplit) return this
    val used = usedPlaces().ifEmpty { listOf(0) }
    return copy(
        parts = parts.mapIndexed { place, part ->
            if (place !in used) return@mapIndexed part
            part.copy(
                categoryError = if (part.categoryId == null) uiText(R.string.error_category_required) else null,
                amountError = (readPart(place, amountOfPart(place)) as? MoneyParser.Result.Error)?.toUiText(decimals)
            )
        },
        splitError = openAmountText().takeIf { openAmount?.signum() != 0 }
    )
}

private fun AddTransactionUiState.usedPlaces(): List<Int> = parts.indices.filter { place ->
    val part = parts[place]
    part.categoryId != null || part.note.isNotBlank() || amountOfPart(place).isNotEmpty()
}

val AddTransactionUiState.hasPartErrors: Boolean
    get() = isSplit && (splitError != null || parts.any { it.categoryError != null || it.amountError != null })

/** What is going to be stored, once [checkParts] has found nothing. A single one is no split transaction. */
internal fun AddTransactionUiState.readParts(): List<TransactionPart> {
    if (!isSplit) return emptyList()
    return usedPlaces().mapNotNull { place ->
        val amount = (readPart(place, amountOfPart(place)) as? MoneyParser.Result.Ok)?.value ?: return@mapNotNull null
        TransactionPart(parts[place].categoryId ?: return@mapNotNull null, amount, parts[place].note.trim())
    }
}

/** The category with this id, also when it can't be chosen any more. */
internal fun AddTransactionUiState.findCategory(id: String?): Category? =
    categories.find { it.id == id } ?: (storedPartCategories + storedCategory).find { it?.id == id }

// For when Android closes the app in the background

internal fun List<PartInput>.toText(): String? = ifEmpty { null }?.let { Json.encodeToString(it) }

internal fun partInputsFromText(text: String?): List<PartInput> = try {
    text?.let { Json.decodeFromString<List<PartInput>>(it) }.orEmpty()
} catch (_: SerializationException) {
    // Kept by another version of the app
    emptyList()
}

package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.sentence.NamedCurrency
import com.youssefsolh.personalwallet.domain.sentence.NamedWallet
import com.youssefsolh.personalwallet.domain.sentence.OtherKind
import com.youssefsolh.personalwallet.domain.sentence.ReadSentence
import com.youssefsolh.personalwallet.domain.sentence.SentenceContext
import com.youssefsolh.personalwallet.domain.sentence.SentenceReader
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.forSearch
import com.youssefsolh.personalwallet.domain.util.tidyTags
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/*
 * A new transaction written or spoken as a sentence, on the form of a transaction. The sentence fills in the form and
 * is gone then. Until the user leaves the form or changes something on it, the state from before can be brought back.
 */

/** What only the screen knows and a sentence needs: the language, and what the categories are called in it. */
class SentenceWording(
    /** The two-letter code of the language of the app. */
    val language: String,
    /** Whether the month stands before the day in a date. */
    val monthFirst: Boolean? = null,
    val nameOf: (Category) -> String = { it.name }
)

class SentenceActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onChanged: (String) -> Unit = {},
    val onFillIn: (SentenceWording) -> Unit = {},
    val onUndo: () -> Unit = {}
)

/** The parts of the form that a sentence can fill in, in the order in which the result names them. */
enum class SentencePart { TYPE, AMOUNT, DAY, WALLET, CATEGORY, DESCRIPTION, TAGS }

/** What has become of a sentence. */
data class FilledIn(
    val parts: Set<SentencePart>,
    /** Why the amount is open although the sentence had one. */
    val note: UiText? = null,
    /** The form from before, with the sentence. */
    val before: AddTransactionUiState,
    /** What the form had right after. As long as it still has, nothing is lost by going back. */
    private val after: List<Any?>
) {
    fun canBeUndone(state: AddTransactionUiState): Boolean = state.contents() == after
}

/**
 * A sentence is offered for a new income or expense, as long as nobody has begun to fill in the form. It stays
 * beside a suggestion that was tapped, so that the others keep their places.
 */
val AddTransactionUiState.offersSentence: Boolean
    get() = sentence == null && !isEditMode && !isSplit && type != TransactionType.TRANSFER && foundInWalletId == null &&
        !byHand.amount && !byHand.description && (chosenSuggestion != null || amount.isEmpty() && description.isEmpty())

private fun AddTransactionUiState.contents(): List<Any?> = listOf(
    type, amount, description, categoryId, parts, sourceWalletId, destinationWalletId, tags, instalments, timestamp.takeIf { byHand.date }
)

internal fun AddTransactionUiState.withSentence(text: String?): AddTransactionUiState =
    copy(sentence = text?.cutTo(SentenceReader.MAX_LENGTH), sentenceNote = null)

/** Reads the sentence on the form. [categories] are those of income and of expenses. */
internal fun AddTransactionUiState.readSentence(reader: SentenceReader, wording: SentenceWording, categories: List<Category>, now: Long): ReadSentence {
    val style = MoneyStyle.of()
    val otherCurrencies = allWallets.filter { wallet -> currencies.none { it.code == wallet.currency } }.distinctBy { it.currency }
    return reader.read(
        sentence.orEmpty(),
        wording.language,
        SentenceContext(
            now = now,
            wallets = allWallets.map { NamedWallet(it.id, it.name, it.currency) },
            categories = categories.map { NamedCategory(it.id, wording.nameOf(it), it.type) },
            currencies = currencies.map { NamedCurrency(it.code, it.symbol, it.decimals) } +
                otherCurrencies.map { NamedCurrency(it.currency, it.currencySymbol, it.currencyDecimals) },
            defaultWalletId = sourceWalletId,
            decimalSeparator = style.decimalSeparator,
            groupingSeparator = style.groupingSeparator,
            monthFirst = wording.monthFirst
        )
    )
}

/** Says that a sentence is about something this form does not do, or null when it is an income or an expense. */
internal fun AddTransactionUiState.whatElse(read: ReadSentence): UiText? = when {
    read.otherKind == OtherKind.DEBT -> uiText(R.string.sentence_is_debt, uiText(R.string.debts_title))
    // Money only gets into savings, and out again, by a transfer
    read.otherKind == OtherKind.TRANSFER || read.walletId != null && allWallets.everyday().none { it.id == read.walletId } ->
        uiText(R.string.sentence_is_transfer, uiText(R.string.type_transfer))
    else -> null
}

/** An income or an expense. Without a word about it, it is what the form was opened for. */
internal fun AddTransactionUiState.typeFor(read: ReadSentence): TransactionType =
    read.type ?: type.takeUnless { it == TransactionType.TRANSFER } ?: TransactionType.EXPENSE

/** The category that earlier entries like this one had, or null when they had different ones. */
internal fun categoryFrom(earlier: List<PastEntry>, description: String): String? {
    val same = earlier.filter { it.description.forSearch() == description.forSearch() }.ifEmpty { earlier }
    return same.map { it.categoryId }.distinct().singleOrNull()
}

/**
 * The form with what was understood. What the sentence does not say stays as it was. [categoryId] is the category to
 * take, already looked up.
 */
internal fun AddTransactionUiState.filledWith(read: ReadSentence, categoryId: String?): AddTransactionUiState {
    val type = typeFor(read)
    val everyday = allWallets.everyday()
    val current = everyday.find { it.id == sourceWalletId }
    // "5 euros" without a wallet is meant for one with euros
    val wallet = everyday.find { it.id == read.walletId }
        ?: current.takeIf { read.currency == null || it?.currency == read.currency }
        ?: everyday.firstOrNull { it.currency == read.currency }
        ?: current
    val isOtherCurrency = read.currency != null && wallet?.currency != read.currency
    val decimals = wallet?.currencyDecimals ?: 0
    val amount = read.amount?.takeIf { wallet != null && !isOtherCurrency && it.stripTrailingZeros().scale() <= decimals }
    val description = read.description.cutTo(Limits.DESCRIPTION_LENGTH)

    val understood = setOfNotNull(
        SentencePart.TYPE.takeIf { type != this.type },
        SentencePart.AMOUNT.takeIf { amount != null },
        SentencePart.DAY.takeIf { read.day != null },
        SentencePart.WALLET.takeIf { wallet != null && (wallet.id == read.walletId || wallet.id != sourceWalletId) },
        SentencePart.CATEGORY.takeIf { categoryId != null },
        SentencePart.DESCRIPTION.takeIf { description.isNotEmpty() },
        SentencePart.TAGS.takeIf { read.tags.isNotEmpty() }
    )
    val filled = copy(
        type = type,
        amount = if (amount != null) MoneyFormatter.plain(amount, decimals) else this.amount,
        description = description.ifEmpty { this.description },
        categoryId = categoryId ?: this.categoryId.takeIf { type == this.type },
        sourceWalletId = wallet?.id ?: sourceWalletId,
        timestamp = read.day?.let { PickerDates.fromPickerMillis(it * LocalDays.DAY_MILLIS, timeOfDayFrom = timestamp) } ?: timestamp,
        tags = (tags + read.tags).tidyTags(),
        byHand = byHand.copy(
            amount = byHand.amount || amount != null,
            description = byHand.description || description.isNotEmpty(),
            category = byHand.category && type == this.type || categoryId != null,
            wallet = byHand.wallet || SentencePart.WALLET in understood,
            date = byHand.date || read.day != null
        ),
        sentence = null,
        sentenceNote = null,
        chosenSuggestion = null,
        matches = emptyList(),
        amountError = null,
        descriptionError = null
    )
    val note = if (isOtherCurrency && read.amount != null) uiText(R.string.sentence_other_currency, read.currency.orEmpty()) else null
    return filled.copy(filledIn = FilledIn(understood, note, before = copy(filledIn = null, sentenceNote = null), after = filled.contents()))
}

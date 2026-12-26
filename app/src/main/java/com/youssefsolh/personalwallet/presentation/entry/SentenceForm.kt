package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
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
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.tidyTags
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.withType
import com.youssefsolh.personalwallet.presentation.viewmodel.withoutSuggestion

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
    val onUndo: () -> Unit = {},
    /** What was pasted is no sentence but the text of a receipt. */
    val onReceiptPasted: (String) -> Unit = {}
)

/** The parts of the form that a sentence can fill in, in the order in which the result names them. */
enum class SentencePart { TYPE, AMOUNT, DAY, WALLET, CATEGORY, DESCRIPTION, TAGS }

/** What has become of a sentence. */
data class FilledIn(
    val parts: Set<SentencePart>,
    /** The form from before, with the sentence. */
    val before: AddTransactionUiState,
    /** The form right after, without this. */
    private val after: AddTransactionUiState,
    /** Why the amount needs a look: the sentence gave none that the form could take. */
    private val aboutAmount: List<UiText> = emptyList(),
    private val aboutDay: UiText? = null,
    private val aboutType: UiText? = null
) {
    /** As long as the form has what it had right after, nothing is lost by going back. */
    fun canBeUndone(state: AddTransactionUiState): Boolean = state.contents() == after.contents()

    /** What the user has to look at, as long as they have not changed it. */
    fun notesFor(state: AddTransactionUiState): List<UiText> =
        aboutAmount.filter { state.amount == after.amount } +
            listOfNotNull(aboutDay.takeIf { state.ownDay == after.ownDay }, aboutType.takeIf { state.type == after.type })
}

/**
 * A sentence is offered for a new income or expense, as long as nobody has begun to fill in the form. It stays
 * beside a suggestion that was tapped, so that the others keep their places.
 */
val AddTransactionUiState.offersSentence: Boolean
    get() = sentence == null && !isEditMode && !isSplit && type != TransactionType.TRANSFER && foundInWalletId == null &&
        !byHand.amount && !byHand.description && (chosenSuggestion != null || amount.isEmpty() && description.isEmpty())

private fun AddTransactionUiState.contents(): List<Any?> = listOf(
    type, amount, description, categoryId, parts, sourceWalletId, debitCard?.id, destinationWalletId, tags, instalments, ownDay
)

/** The day the user or the sentence has set. Any other is today, and moves on with it. */
private val AddTransactionUiState.ownDay: Long? get() = timestamp.takeIf { byHand.date }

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
            wallets = allWallets.map { NamedWallet(it.id, it.name, it.currency) } + namedCards(),
            categories = categories.map { NamedCategory(it.id, wording.nameOf(it), it.type) },
            currencies = currencies.map { NamedCurrency(it.code, it.symbol, it.decimals) } +
                otherCurrencies.map { NamedCurrency(it.currency, it.currencySymbol, it.currencyDecimals) },
            defaultWalletId = sourceWalletId,
            decimalSeparator = style.decimalSeparator,
            groupingSeparator = style.groupingSeparator,
            monthFirst = wording.monthFirst,
            type = type.takeUnless { it == TransactionType.TRANSFER }
        )
    )
}

private const val CARD = "card:"

/** "With my Visa" can be a debit card. Then the money leaves its account. */
private fun AddTransactionUiState.namedCards(): List<NamedWallet> = debitCards.mapNotNull { card ->
    allWallets.find { it.id == card.walletId }?.let { NamedWallet(CARD + card.id, card.name, it.currency, accountId = it.id) }
}

/**
 * The wallet that was named, or the account of a debit card with the card. A wallet and a card can have the same name,
 * because some people had made a wallet for their card before there were any. Then it is the card. When a credit card is
 * called that as well, nobody can tell, and the form keeps its wallet. A card that pays from two accounts is there twice:
 * then it is the one in the currency that was said, or else that of the wallet on the form.
 */
private fun AddTransactionUiState.paidWith(read: ReadSentence): Pair<String?, DebitCard?> {
    val id = read.walletId ?: return null to null
    val named = debitCards.find { CARD + it.id == id }?.name ?: allWallets.find { it.id == id }?.name ?: return id to null
    val same = debitCards.filter { it.name.forSearch() == named.forSearch() }
    if (same.isEmpty()) return id to null
    if (allWallets.any { it.isCard && it.name.forSearch() == named.forSearch() }) return null to null
    val card = same.firstOrNull { card -> read.currency != null && allWallets.any { it.id == card.walletId && it.currency == read.currency } }
        ?: same.firstOrNull { it.walletId == sourceWalletId }
        ?: same.first()
    return card.walletId to card
}

/** Says that a sentence is about something this form does not do, or null when it is an income or an expense. */
internal fun AddTransactionUiState.whatElse(read: ReadSentence): UiText? = when {
    read.otherKind == OtherKind.DEBT -> uiText(R.string.sentence_is_debt, uiText(R.string.debts_title))
    // Money only gets into savings, and out again, by a transfer
    read.otherKind == OtherKind.TRANSFER || paidWith(read).first?.let { id -> allWallets.everyday().none { it.id == id } } == true ->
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
 * The form with what was understood. What the sentence does not say stays as the user has set it, and what a suggestion
 * had filled in goes. [categoryId] is the category to take, already looked up.
 */
internal fun AddTransactionUiState.filledWith(read: ReadSentence, categoryId: String?): AddTransactionUiState {
    // The user may have made another form of it while the field for the sentence was open
    val form = withoutSuggestion().run { withType(typeFor(read)) }
    val everyday = form.allWallets.everyday()
    val current = everyday.find { it.id == form.sourceWalletId }
    // "5 euros" without a wallet is meant for one with euros
    val (walletId, card) = form.paidWith(read)
    val wallet = everyday.find { it.id == walletId }
        ?: current.takeIf { read.currency == null || it?.currency == read.currency }
        ?: everyday.firstOrNull { it.currency == read.currency }
        ?: current
    val isOtherCurrency = read.isCurrencyUnclear || read.currency != null && wallet?.currency != read.currency
    val decimals = wallet?.currencyDecimals ?: 0
    val amount = read.amount?.takeIf { wallet != null && !isOtherCurrency && it.stripTrailingZeros().scale() <= decimals }
    val description = read.description.cutTo(Limits.DESCRIPTION_LENGTH)
    // One in several categories keeps them
    val category = categoryId.takeUnless { form.isSplit }

    val understood = setOfNotNull(
        SentencePart.TYPE.takeIf { form.type != type },
        SentencePart.AMOUNT.takeIf { amount != null },
        SentencePart.DAY.takeIf { read.day != null },
        SentencePart.WALLET.takeIf { wallet != null && (wallet.id == walletId || wallet.id != form.sourceWalletId) },
        SentencePart.CATEGORY.takeIf { category != null },
        SentencePart.DESCRIPTION.takeIf { description.isNotEmpty() },
        SentencePart.TAGS.takeIf { read.tags.isNotEmpty() }
    )
    val filled = form.copy(
        amount = if (amount != null) MoneyFormatter.plain(amount, decimals) else form.amount,
        description = description.ifEmpty { form.description },
        categoryId = category ?: form.categoryId,
        sourceWalletId = wallet?.id ?: form.sourceWalletId,
        debitCardId = if (wallet?.id == walletId) card?.id else form.debitCardId,
        timestamp = read.day?.let { PickerDates.fromPickerMillis(it * LocalDays.DAY_MILLIS, timeOfDayFrom = timestamp) } ?: timestamp,
        tags = (tags + read.tags).tidyTags(),
        byHand = form.byHand.copy(
            amount = form.byHand.amount || amount != null,
            description = form.byHand.description || description.isNotEmpty(),
            category = form.byHand.category || category != null,
            wallet = form.byHand.wallet || SentencePart.WALLET in understood,
            card = if (wallet?.id == walletId) card != null else form.byHand.card,
            date = byHand.date || read.day != null
        ),
        sentence = null,
        sentenceNote = null,
        filledIn = null,
        matches = emptyList(),
        amountError = null,
        splitError = null,
        descriptionError = null
    )
    val aboutAmount = if (amount != null) emptyList() else listOfNotNull(
        when {
            read.isCurrencyUnclear && read.amount != null -> uiText(R.string.sentence_unclear_currency)
            isOtherCurrency && read.amount != null -> uiText(R.string.sentence_other_currency, read.currency.orEmpty())
            filled.amount.isEmpty() -> uiText(R.string.sentence_amount_missing)
            else -> null
        },
        uiText(R.string.sentence_amount_kept).takeIf { filled.amount.isNotEmpty() }
    )
    return filled.copy(
        filledIn = FilledIn(
            parts = understood,
            before = copy(filledIn = null, sentenceNote = null),
            after = filled,
            aboutAmount = aboutAmount,
            aboutDay = uiText(R.string.sentence_in_future).takeIf { read.isInFuture },
            aboutType = uiText(R.string.sentence_type_unsure).takeIf { read.isTypeUnsure && filled.type == TransactionType.EXPENSE }
        )
    )
}

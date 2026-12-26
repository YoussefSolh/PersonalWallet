package com.youssefsolh.personalwallet.presentation.viewmodel

import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.isPaidByOthers
import com.youssefsolh.personalwallet.domain.usecase.SharedExpenseUseCase
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.presentation.entry.SharingActions
import com.youssefsolh.personalwallet.presentation.entry.SharingInput
import com.youssefsolh.personalwallet.presentation.entry.checkSharing
import com.youssefsolh.personalwallet.presentation.entry.currencyCode
import com.youssefsolh.personalwallet.presentation.entry.isPaidByOther
import com.youssefsolh.personalwallet.presentation.entry.readSharing
import com.youssefsolh.personalwallet.presentation.entry.shared
import com.youssefsolh.personalwallet.presentation.entry.sharingFromText
import com.youssefsolh.personalwallet.presentation.entry.sharingInputOf
import com.youssefsolh.personalwallet.presentation.entry.spent
import com.youssefsolh.personalwallet.presentation.entry.unit
import com.youssefsolh.personalwallet.presentation.entry.withPayingWallet
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.canBeRepeated
import com.youssefsolh.personalwallet.domain.model.debitCardWalletId
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.model.userDescription
import com.youssefsolh.personalwallet.domain.model.withNote
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.sentence.SentenceReader
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnsweredInterest
import com.youssefsolh.personalwallet.domain.usecase.FindDescriptionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetEntryHabitsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.InstalmentsUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.belongsElsewhere
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.canHaveDebitCards
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.everyday
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.splitIntoTags
import com.youssefsolh.personalwallet.presentation.cards.checkInstalments
import com.youssefsolh.personalwallet.presentation.cards.instalmentMonths
import com.youssefsolh.personalwallet.presentation.entry.FilledIn
import com.youssefsolh.personalwallet.presentation.entry.PartInput
import com.youssefsolh.personalwallet.presentation.entry.PreparedEntry
import com.youssefsolh.personalwallet.presentation.entry.ReceiptActions
import com.youssefsolh.personalwallet.presentation.entry.ReceiptOnForm
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.SentenceActions
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.entry.SplitActions
import com.youssefsolh.personalwallet.presentation.entry.Undo
import com.youssefsolh.personalwallet.presentation.entry.categoryFrom
import com.youssefsolh.personalwallet.presentation.entry.checkParts
import com.youssefsolh.personalwallet.presentation.entry.decimals
import com.youssefsolh.personalwallet.presentation.entry.filledWith
import com.youssefsolh.personalwallet.presentation.entry.findCategory
import com.youssefsolh.personalwallet.presentation.entry.hasPartErrors
import com.youssefsolh.personalwallet.presentation.entry.isBetweenEverydayWallets
import com.youssefsolh.personalwallet.presentation.entry.partInputsFromText
import com.youssefsolh.personalwallet.presentation.entry.readAmount
import com.youssefsolh.personalwallet.presentation.entry.readFee
import com.youssefsolh.personalwallet.presentation.entry.readParts
import com.youssefsolh.personalwallet.presentation.entry.readReceived
import com.youssefsolh.personalwallet.presentation.entry.readSentence
import com.youssefsolh.personalwallet.presentation.entry.receiptContext
import com.youssefsolh.personalwallet.presentation.entry.receiptOffer
import com.youssefsolh.personalwallet.presentation.entry.receivedByHand
import com.youssefsolh.personalwallet.presentation.entry.savedEntryText
import com.youssefsolh.personalwallet.presentation.entry.takesMoreThanSaved
import com.youssefsolh.personalwallet.presentation.entry.toText
import com.youssefsolh.personalwallet.presentation.entry.typeFor
import com.youssefsolh.personalwallet.presentation.entry.whatElse
import com.youssefsolh.personalwallet.presentation.entry.withPartIn
import com.youssefsolh.personalwallet.presentation.entry.withReceiptTaken
import com.youssefsolh.personalwallet.presentation.entry.withReceived
import com.youssefsolh.personalwallet.presentation.entry.withSentence
import com.youssefsolh.personalwallet.presentation.entry.withoutReceiptTaken
import com.youssefsolh.personalwallet.presentation.navigation.SharedReceipt
import com.youssefsolh.personalwallet.presentation.rates.RateChoice
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Adds an income, an expense or a transfer, also as a copy of an earlier one, or edits one.
 *
 * The form's contents live here, so they survive the screen being rebuilt. In edit
 * mode the stored row is the starting point and only the fields on the form are
 * replaced, so debt flags, links and currency data survive the edit. For a transfer
 * the source wallet is the row's own `fromWalletId`, whichever wallet the screen was
 * opened from.
 *
 * Suggestions fill in only what the user has not set by hand, see [ByHand].
 */
@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    private val addTransactionUseCase: AddTransactionUseCase,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    private val getAllWalletsUseCase: GetAllWalletsUseCase,
    private val getTransactionByIdUseCase: GetTransactionByIdUseCase,
    private val updateTransactionUseCase: UpdateTransactionUseCase,
    private val getCategoryByIdUseCase: GetCategoryByIdUseCase,
    private val getEntryHabitsUseCase: GetEntryHabitsUseCase,
    private val findDescriptionsUseCase: FindDescriptionsUseCase,
    private val currencyRepository: CurrencyRepository,
    private val savedEntries: SavedEntries,
    private val instalmentsUseCase: InstalmentsUseCase,
    private val debitCardRepository: DebitCardRepository,
    private val sharedExpense: SharedExpenseUseCase,
    savedState: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddTransactionUiState(habits = null))
    val uiState: StateFlow<AddTransactionUiState> = _uiState.asStateFlow()

    private val form = FormMemory(savedState, _uiState, notes = setOf(ID, BY_HAND, NEW_CATEGORY_FOR)) { state ->
        state.takeUnless { it.recordId.isEmpty() || it.isLoading || it.isSaved }?.let {
            mapOf(
                ID to it.recordId,
                IS_NEW to (!it.isEditMode).toString(),
                "type" to it.type.name,
                "amount" to it.amount,
                "description" to it.description,
                "category" to it.categoryId,
                "parts" to it.parts.toText(),
                "sharing" to it.sharing?.toText(),
                NEW_CATEGORY_FOR to it.newCategoryFor?.toString(),
                "wallet" to it.sourceWalletId,
                "debit_card" to it.debitCardId,
                // The one that is shown, which is only the user's choice after they have chosen
                "destination" to (it.destinationWalletId ?: it.destinationWallet?.id).takeIf { _ -> it.type == TransactionType.TRANSFER },
                "received" to it.receivedByHand,
                "fee" to it.fee,
                "instalments" to it.instalments,
                "debt" to it.isDebt.toString(),
                "tags" to it.tags.joinToString("\n"),
                "sentence" to it.sentence?.ifEmpty { null },
                "timestamp" to it.timestamp.toString(),
                "found_in" to it.foundInWalletId,
                BY_HAND to it.byHand.toText(),
                // Those of a new transaction go away with the form. The photos themselves are kept elsewhere
                "photos" to (it.hasPhotos && !it.isEditMode).toString()
            )
        }
    }
    val hasChanges: Flow<Boolean> = form.hasChanges
    val isUntouched: Flow<Boolean> = form.isUntouched

    /** For a transaction in several categories. */
    val split = SplitActions(_uiState::update)

    /** For an expense that is shared with friends. */
    val sharing = SharingActions(_uiState::update)

    /** For a transaction written or spoken as a sentence. */
    val sentence = SentenceActions(
        onOpen = { _uiState.update { it.withSentence("").copy(filledIn = null) } },
        onClose = { _uiState.update { it.withSentence(null) } },
        onChanged = { text -> _uiState.update { it.withSentence(text) } },
        onFillIn = ::fillInFromSentence,
        onUndo = ::undoFillingIn,
        onReceiptPasted = { text ->
            _uiState.update { it.withSentence(null) }
            readReceiptText(text)
        }
    )
    private val sentenceReader = SentenceReader()

    /** For a receipt: what is on a new photo of it, or its text. */
    val receipt = ReceiptActions(
        onPictureRead = ::readReceiptPicture,
        onTake = { _uiState.update { it.withReceiptTaken() } },
        onUndo = { _uiState.update { it.withoutReceiptTaken() } }
    )
    private val receiptReader = ReceiptReader()

    /** The text of a receipt that was shared with the app, until there is a wallet to read it for. */
    private var sharedText: String? = null
    private var readingSentence: Job? = null

    private val selectedType = MutableStateFlow(TransactionType.EXPENSE)

    /** What is being typed as the description. Empty again once an earlier one has been taken over. */
    private val typedDescription = MutableStateFlow("")
    private var started = false

    /** The account and the day of interest that the app has asked for with this form. */
    private var interest: Pair<String, Long>? = null

    /**
     * Starts the form: empty, as a copy of [repeatId], or with [transactionId] to edit it. An
     * empty one is for [type], and for [walletId] when it was opened from a wallet. With a
     * [foundAmount] it is about something the bank has and the wallet has not. [prepared] is what is known already of
     * something the app has suggested. Safe to call again.
     */
    fun start(
        walletId: String? = null,
        type: TransactionType? = null,
        repeatId: String? = null,
        transactionId: String? = null,
        foundAmount: String? = null,
        prepared: PreparedEntry? = null
    ) {
        if (started) return
        started = true
        val last = form.last
        // The edited transaction may have become a new one by "Repeat" before Android closed the app
        val editedId = transactionId.takeUnless { last?.get(IS_NEW).toBoolean() }
        // Then it comes back as a whole: the transaction it is a copy of may be gone by now
        val isKeptCopy = last != null && editedId == null && (repeatId != null || transactionId != null)
        val firstType = type ?: TransactionType.EXPENSE
        val openedFrom = walletId.takeIf { repeatId == null && transactionId == null }
        interest = prepared?.takeIf { it.isInterest }?.day?.let { day -> openedFrom?.let { it to day } }
        if (prepared?.hasReceipt == true) sharedText = SharedReceipt.take()
        selectedType.value = firstType
        form.filledIn {
            _uiState.update {
                it.copy(
                    recordId = editedId ?: newId(),
                    type = firstType,
                    sourceWalletId = openedFrom,
                    amount = foundAmount ?: prepared?.amount.orEmpty(),
                    categoryId = prepared?.categoryId,
                    destinationWalletId = prepared?.toWalletId,
                    debitCardId = prepared?.debitCardId,
                    timestamp = prepared?.day?.let { day -> prepared.momentOn(day, it.timestamp) } ?: it.timestamp,
                    foundInWalletId = openedFrom.takeIf { foundAmount != null },
                    byHand = ByHand(
                        amount = foundAmount != null || prepared?.amount != null,
                        category = prepared?.categoryId != null,
                        wallet = openedFrom != null,
                        date = prepared?.day != null,
                        card = prepared?.debitCardId != null
                    ),
                    isEditMode = editedId != null,
                    isLoading = editedId != null || repeatId != null || isKeptCopy
                )
            }
        }

        watchCategories()
        watchCurrencies()
        watchDebitCards()
        watchWallets()
        watchDescription()
        readPeople()
        when {
            editedId != null -> load(editedId)
            repeatId != null && !isKeptCopy -> load(repeatId, asCopy = true)
            else -> putBack()
        }
    }

    /** What was on the form when Android closed the app. */
    private fun putBack() {
        val kept = form.kept() ?: return
        _uiState.update { it.restored(kept).withWallet() }
        onShown()
    }

    /**
     * The screen came to the front. A new transaction is about today, also when the form has been
     * open since yesterday, unless the user has picked a day.
     */
    fun onShown() = form.filledIn {
        _uiState.update { if (it.isEditMode || it.byHand.date) it else it.copy(timestamp = System.currentTimeMillis()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchCategories() {
        viewModelScope.launch {
            selectedType
                .flatMapLatest { type -> categoriesFor(type) }
                .collect { categories -> _uiState.update { it.copy(categories = categories) } }
        }
    }

    /** The categories the user can pick for [type]. Transfers have none. */
    private fun categoriesFor(type: TransactionType): Flow<List<Category>> =
        if (type == TransactionType.TRANSFER) {
            flowOf(emptyList())
        } else {
            flow { emitAll(getCategoriesUseCase(type)) }.catch { emit(emptyList()) }
        }

    /** For what arrives in a wallet with another currency. Without them the user has to say it. */
    private fun watchCurrencies() {
        viewModelScope.launch {
            flow { emitAll(currencyRepository.getAllCurrencies()) }
                .catch { Log.w(TAG, "Reading the exchange rates failed", it) }
                .collect { currencies -> _uiState.update { it.copy(currencies = currencies) } }
        }
    }

    private fun watchDebitCards() {
        viewModelScope.launch {
            debitCardRepository.getAllIncludingDeleted()
                .catch { Log.w(TAG, "Reading the debit cards failed", it) }
                .collect { cards -> _uiState.update { it.copy(allDebitCards = cards) } }
        }
    }

    /** Who to offer for sharing an expense. Without them the names can be typed. */
    private fun readPeople() {
        viewModelScope.launch {
            resultOf { sharedExpense.people() }
                .onSuccess { names -> _uiState.update { it.copy(knownPeople = names) } }
                .onFailure { Log.w(TAG, "Reading the names of people failed", it) }
        }
    }

    private fun watchWallets() {
        val readingHabits = viewModelScope.async {
            resultOf { getEntryHabitsUseCase(System.currentTimeMillis()) }
                .onFailure { Log.w(TAG, "Reading earlier entries failed", it) }
                .getOrDefault(EntryHabits.NONE)
        }
        viewModelScope.launch {
            flow { emitAll(getAllWalletsUseCase()) }
                .catch { e -> _uiState.update { it.copy(loadError = e.toUiText(R.string.transaction_load_failed)) } }
                .collect { wallets ->
                    // Together, so that the form does not begin with one wallet and change to another
                    val habits = readingHabits.await()
                    form.filledIn {
                        _uiState.update { it.copy(habits = habits, allWallets = wallets, areWalletsLoaded = true).withWallet() }
                    }
                    sharedText?.takeIf { _uiState.value.sourceWallet != null }?.let { text ->
                        sharedText = null
                        readReceiptText(text, isShared = true)
                    }
                }
        }
    }

    /** Looks for earlier descriptions while one is being typed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchDescription() {
        viewModelScope.launch {
            combine(typedDescription, selectedType) { typed, type -> typed to type }
                .mapLatest { (typed, type) ->
                    if (typed.isBlank()) {
                        emptyList()
                    } else {
                        resultOf { findDescriptionsUseCase(type, typed, System.currentTimeMillis()) }
                            .onFailure { Log.w(TAG, "Looking for earlier descriptions failed", it) }
                            .getOrDefault(emptyList())
                    }
                }
                .collect { found -> _uiState.update { it.copy(matches = found.mapNotNull(it::suggestionFrom)) } }
        }
    }

    private fun load(transactionId: String, asCopy: Boolean = false) {
        viewModelScope.launch {
            try {
                val wallets = getAllWalletsUseCase().first()
                val transaction = getTransactionByIdUseCase(transactionId)?.orItsTransfer()
                    ?: throw DomainException(DomainError.TRANSACTION_NOT_FOUND)
                transaction.belongsElsewhere?.let { throw DomainException(it) }
                val category = getCategoryByIdUseCase.evenIfDeleted(transaction.categoryId)
                val partCategories = transaction.parts.mapNotNull { getCategoryByIdUseCase.evenIfDeleted(it.categoryId) }
                val fee = findFeeOf(transaction)
                val debts = if (transaction.sharedTotal == null) emptyList() else sharedExpense.debtsOf(transaction.id)
                val currencies = if (transaction.isPaidByOthers) currencyRepository.getAllCurrencies().first() else emptyList()
                selectedType.value = transaction.type
                form.filledIn {
                    _uiState.update {
                        val shown = it.copy(allWallets = wallets, currencies = currencies.ifEmpty { it.currencies }).showing(transaction, fee, debts)
                        if (asCopy) {
                            // Filed anew, so under a category that can still be chosen
                            shown.withoutCategories((partCategories + category).filter { it?.canBeChosen == false }.map { it?.id })
                                .run { if (category == null) copy(categoryId = null) else this }.withWallet()
                        } else {
                            shown.copy(
                                recordId = transaction.id,
                                stored = transaction,
                                storedFee = fee,
                                storedDebts = debts,
                                timestamp = transaction.timestamp,
                                isDebt = transaction.isDebt,
                                canBeRepeated = transaction.canBeRepeated,
                                storedCategory = category,
                                storedPartCategories = partCategories
                            )
                        }
                    }
                }
                putBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = e.toUiText(R.string.transaction_load_failed)) }
            }
        }
    }

    /** The fee of a transfer is changed where it was entered, in the form of the transfer. */
    private suspend fun Transaction.orItsTransfer(): Transaction =
        relatedTransactionId?.takeIf { isTransferFee }?.let { getTransactionByIdUseCase(it) } ?: this

    private suspend fun findFeeOf(transaction: Transaction): Transaction? =
        if (transaction.type == TransactionType.TRANSFER) getTransactionByIdUseCase.feeOf(transaction.id) else null

    private val Category.canBeChosen: Boolean get() = !isDeleted && id !in SystemCategories.ids

    /** The form with the contents of [transaction]. All of it counts as set by hand: a suggestion must not change it. */
    private fun AddTransactionUiState.showing(
        transaction: Transaction,
        fee: Transaction?,
        debts: List<PersonDebtWithPayments>
    ): AddTransactionUiState {
        val isTransfer = transaction.type == TransactionType.TRANSFER
        val source = allWallets.find { it.id == transaction.sourceId }
        val decimals = if (transaction.isPaidByOthers) {
            currencies.find { it.code == transaction.originalCurrency }?.decimals ?: CurrencyDecimals.of(transaction.originalCurrency)
        } else {
            source.decimals
        }
        return copy(
            isLoading = false,
            type = transaction.type,
            amount = MoneyFormatter.plain(transaction.sharedTotal ?: transaction.amount, decimals),
            sharing = sharingInputOf(transaction, debts, decimals),
            fee = fee?.let { amountText(it.amount, source) }.orEmpty(),
            description = transaction.userDescription,
            categoryId = transaction.categoryId.takeUnless { isTransfer },
            parts = transaction.parts.map { PartInput(it.categoryId, MoneyFormatter.plain(it.amount, decimals), it.description) },
            sourceWalletId = transaction.sourceId,
            debitCardId = transaction.debitCardId,
            destinationWalletId = transaction.toWalletId.takeIf { isTransfer },
            tags = transaction.tags,
            byHand = ByHand(amount = true, description = true, category = true, wallet = true, card = transaction.debitCardId != null)
        )
    }

    /**
     * A new transaction always has a wallet: the one it was opened from or that was chosen,
     * otherwise the one used last. And it does not go to a wallet that is no longer offered: the
     * transfer it is a copy of may have gone to one that was deleted since. An edited one keeps
     * its own.
     */
    private fun AddTransactionUiState.withWallet(): AddTransactionUiState {
        if (isEditMode || isLoading || !areWalletsLoaded) return this
        val form = if (sourceWallet in sourceWallets) this else withLastWallet()
        return if (form.destinationWallet in form.otherWallets) form else form.copy(destinationWalletId = null, receivedInput = null, receivedRate = null)
    }

    private fun AddTransactionUiState.restored(kept: Map<String, String?>): AddTransactionUiState {
        val type = kept["type"]?.let { TransactionType.valueOf(it) } ?: return this
        selectedType.value = type
        return copy(
            recordId = kept[ID] ?: recordId,
            type = type,
            amount = kept["amount"].orEmpty(),
            description = kept["description"].orEmpty(),
            categoryId = kept["category"],
            parts = partInputsFromText(kept["parts"]),
            sharing = sharingFromText(kept["sharing"]),
            newCategoryFor = kept[NEW_CATEGORY_FOR]?.toIntOrNull(),
            sourceWalletId = kept["wallet"],
            debitCardId = kept["debit_card"],
            destinationWalletId = kept["destination"],
            receivedInput = kept["received"].takeIf { text -> RateChoice.named(text) == null },
            receivedRate = RateChoice.named(kept["received"]),
            fee = kept["fee"].orEmpty(),
            instalments = kept["instalments"],
            isDebt = kept["debt"].toBoolean(),
            tags = kept["tags"].orEmpty().splitIntoTags(),
            sentence = kept["sentence"],
            timestamp = kept["timestamp"]?.toLongOrNull() ?: timestamp,
            foundInWalletId = kept["found_in"],
            byHand = ByHand.fromText(kept[BY_HAND].orEmpty()),
            isLoading = false
        )
    }

    fun onTypeSelected(type: TransactionType) {
        if (type == _uiState.value.type) return
        selectedType.value = type
        _uiState.update { it.withType(type) }
    }

    fun onAmountChanged(amount: String) = _uiState.update {
        it.copy(
            amount = MoneyParser.shorten(amount),
            byHand = it.byHand.copy(amount = amount.isNotEmpty()),
            amountError = null,
            splitError = null,
            sharingError = null,
            receivedError = null
        )
    }

    /** What really arrived in another currency. From then on it no longer follows the rate. */
    fun onReceivedChanged(text: String) =
        _uiState.update { it.withReceived(MoneyParser.shorten(text)) }

    /** What a transfer cost. */
    fun onFeeChanged(text: String) = _uiState.update { it.copy(fee = MoneyParser.shorten(text), feeError = null) }

    /** The number of months as typed, or null for a purchase that is paid at once. */
    fun onInstalmentsChanged(months: String?) = _uiState.update { it.copy(instalments = months, instalmentsError = null) }

    fun onDebtToggled(isDebt: Boolean) = _uiState.update { it.copy(isDebt = isDebt, descriptionError = null) }

    fun onDescriptionChanged(description: String) {
        val kept = description.cutTo(Limits.DESCRIPTION_LENGTH)
        _uiState.update {
            it.copy(
                description = kept,
                byHand = it.byHand.copy(description = kept.isNotEmpty()),
                descriptionError = lengthError(description, Limits.DESCRIPTION_LENGTH)
            )
        }
        typedDescription.value = kept
    }

    fun onCategorySelected(category: Category) = chooseCategory(category.id)

    /** A category made from this form, for the type it has. */
    fun onCategoryCreated(categoryId: String) {
        val place = _uiState.value.newCategoryFor?.takeIf { it in _uiState.value.parts.indices }
        if (place == null) chooseCategory(categoryId) else _uiState.update { it.withPartIn(place, categoryId).copy(newCategoryFor = null) }
    }

    private fun chooseCategory(categoryId: String) = _uiState.update {
        it.copy(categoryId = categoryId, byHand = it.byHand.copy(category = true))
    }

    /** Takes over an earlier entry as a whole. It is offered only while nothing has been typed. */
    fun onSuggestionChosen(suggestion: EntrySuggestion) = _uiState.update {
        it.copy(byHand = it.byHand.copy(category = false)).filledWith(suggestion).copy(chosenSuggestion = suggestion.entry)
    }

    /** Completes the description that is being typed, and fills in what is still open. */
    fun onMatchChosen(match: EntrySuggestion) {
        _uiState.update { it.filledWith(match) }
        typedDescription.value = ""
    }

    private fun AddTransactionUiState.filledWith(suggestion: EntrySuggestion): AddTransactionUiState = copy(
        description = suggestion.entry.description,
        categoryId = if (byHand.category) categoryId else suggestion.category?.id,
        sourceWalletId = suggestion.wallet?.id?.takeUnless { byHand.wallet } ?: sourceWalletId,
        debitCardId = if (byHand.wallet) debitCardId else suggestion.entry.debitCardId,
        amount = when {
            byHand.amount -> amount
            takesAmountOf(suggestion) -> amountText(suggestion.entry.amount, suggestion.wallet)
            else -> ""
        },
        amountError = null,
        descriptionError = null
    )

    /** Reads the sentence and fills in the form. Nothing is saved, and the sentence is not kept. */
    private fun fillInFromSentence(wording: SentenceWording) {
        val state = _uiState.value
        if (state.sentence.isNullOrBlank() || readingSentence?.isActive == true) return
        readingSentence = viewModelScope.launch {
            val categories = categoriesFor(TransactionType.EXPENSE).first() + categoriesFor(TransactionType.INCOME).first()
            // What a suggestion had filled in was about something else
            val clean = state.withoutSuggestion()
            val read = withContext(Dispatchers.Default) { clean.readSentence(sentenceReader, wording, categories, System.currentTimeMillis()) }
            val type = clean.typeFor(read)
            val categoryId = (read.categoryId ?: earlierCategory(type, read.description))?.takeIf { id -> categories.any { it.id == id && it.type == type } }
            // Something was typed in the meantime, or the form is for something else now
            if (_uiState.value.run { sentence != state.sentence || this.type != state.type }) return@launch
            // After having been told once, the user may go on all the same
            val whatElse = state.whatElse(read).takeIf { state.sentenceNote == null }
            if (whatElse != null) {
                _uiState.update { it.copy(sentenceNote = whatElse) }
                return@launch
            }
            selectedType.value = type
            typedDescription.value = ""
            _uiState.update { it.filledWith(read, categoryId) }
        }
    }

    private suspend fun earlierCategory(type: TransactionType, description: String): String? =
        resultOf { categoryFrom(findDescriptionsUseCase(type, description, System.currentTimeMillis()), description) }
            .onFailure { Log.w(TAG, "Looking for earlier descriptions failed", it) }
            .getOrNull()

    /** The form as it was before, with the sentence to change it. */
    private fun undoFillingIn() {
        // What is being saved is this form, not the one from before
        if (_uiState.value.run { isSaving || isSaved }) return
        val before = _uiState.value.run { filledIn?.takeIf { it.canBeUndone(this) }?.before } ?: return
        selectedType.value = before.type
        _uiState.update {
            // What the database has said since is newer
            before.copy(
                allWallets = it.allWallets, allDebitCards = it.allDebitCards, currencies = it.currencies, habits = it.habits,
                hasPhotos = it.hasPhotos, message = it.message,
                categories = if (it.type == before.type) it.categories else before.categories
            )
        }
    }

    private fun readReceiptPicture(contents: PictureContents) {
        val state = _uiState.value
        val context = state.receiptContext() ?: return
        viewModelScope.launch {
            val read = withContext(Dispatchers.Default) { receiptReader.readPicture(contents, context) }
            // One line at a time: what was taken over from an earlier photo can still be undone
            _uiState.update { if (read.isEmpty || it.receipt?.taken != null) it else it.copy(receipt = ReceiptOnForm(read, isPicture = true)) }
        }
    }

    /** Fills in what other numbers on the receipt prove, and offers the rest. Nothing is saved, and the text is not kept. */
    private fun readReceiptText(text: String, isShared: Boolean = false) {
        val context = _uiState.value.receiptContext() ?: return
        viewModelScope.launch {
            val read = withContext(Dispatchers.Default) { receiptReader.readText(text, context) }
            val fillIn = {
                _uiState.update {
                    val offered = it.copy(receipt = ReceiptOnForm(read, isPicture = false))
                    when {
                        offered.receiptOffer == null -> it.copy(message = uiText(R.string.receipt_nothing_found))
                        read.amount == null || read.isProven -> offered.withReceiptTaken()
                        else -> offered
                    }
                }
            }
            // The form was opened for a shared text, so nothing of it is a change by the user yet
            if (isShared) form.filledIn(fillIn) else fillIn()
        }
    }

    fun onTagsChanged(tags: List<String>) = _uiState.update { it.copy(tags = tags) }

    fun onWalletSelected(wallet: Wallet) = onPaidWith(wallet, card = null)

    /** The money leaves the account of the [card], or the [wallet] itself. */
    fun onPaidWith(wallet: Wallet, card: DebitCard?) = _uiState.update {
        it.copy(
            sourceWalletId = wallet.id,
            debitCardId = card?.id,
            // Choosing the destination as the source swaps the two
            destinationWalletId = if (wallet.id == it.destinationWallet?.id) it.sourceWalletId else it.destinationWalletId,
            byHand = it.byHand.copy(wallet = true, card = card != null),
            destinationError = null,
            // It was an amount in another currency, or for another one
            receivedInput = it.receivedInput.takeIf { _ -> wallet.id == it.sourceWalletId },
            receivedRate = it.receivedRate.takeIf { _ -> wallet.id == it.sourceWalletId },
            receivedError = null
        )
    }

    fun onDestinationSelected(wallet: Wallet) = _uiState.update {
        it.copy(
            destinationWalletId = wallet.id,
            destinationError = null,
            receivedInput = it.receivedInput.takeIf { _ -> wallet.id == it.destinationWallet?.id },
            receivedRate = it.receivedRate.takeIf { _ -> wallet.id == it.destinationWallet?.id },
            receivedError = null
        )
    }

    /** [pickerMillis] is the value from a date picker: midnight UTC of the chosen day. */
    fun onDatePicked(pickerMillis: Long) = _uiState.update {
        it.copy(
            timestamp = PickerDates.fromPickerMillis(pickerMillis, timeOfDayFrom = it.timestamp),
            byHand = it.byHand.copy(date = true)
        )
    }

    /** The photos are kept elsewhere, under the id of the transaction. */
    fun onHasPhotosChanged(hasPhotos: Boolean) = _uiState.update { it.copy(hasPhotos = hasPhotos) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    /**
     * Turns the edited transaction into a new one, dated today, with everything that is on the
     * form. What is stored stays as it is.
     */
    fun repeat() {
        // A new transaction is filed under a category that can still be chosen
        val lostCategories = with(_uiState.value) { storedPartCategories + storedCategory }.filter { it?.canBeChosen == false }.map { it?.id }
        _uiState.update {
            it.copy(
                recordId = newId(),
                stored = null,
                storedFee = null,
                storedDebts = emptyList(),
                isEditMode = false,
                isDebt = false,
                storedCategory = null,
                storedPartCategories = emptyList(),
                timestamp = System.currentTimeMillis(),
                foundInWalletId = null,
                byHand = it.byHand.copy(date = false),
                message = uiText(R.string.entry_repeated)
            ).withoutCategories(lostCategories).withWallet()
        }
    }

    private fun AddTransactionUiState.withoutCategories(ids: List<String?>): AddTransactionUiState = copy(
        categoryId = categoryId.takeUnless { it in ids },
        parts = parts.map { if (it.categoryId in ids) it.copy(categoryId = null) else it }
    )

    /** Checks the form and saves it. Problems are reported next to the field they belong to. */
    fun save() {
        val state = _uiState.value
        // Once saved the screen is on its way out; a tap that still lands must not save again
        if (state.isSaving || state.isSaved || state.isLoading) return

        val existing = state.stored
        val isTransfer = state.type == TransactionType.TRANSFER
        val decimals = state.decimals
        val amount = state.readAmount()
        val received = state.readReceived()
        val fee = state.readFee()
        val description = state.description.trim().cutTo(Limits.DESCRIPTION_LENGTH)
        val destinationId = state.destinationWalletId ?: state.destinationWallet?.id
        val checked = state.copy(
            amountError = when {
                amount is MoneyParser.Result.Error -> amount.toUiText(decimals)
                state.takesMoreThanSaved -> uiText(R.string.error_goal_more_than_in_it)
                else -> null
            },
            // A debt is found again by its description, so it needs one
            descriptionError = if (state.descriptionRequired && description.isEmpty()) uiText(R.string.error_description_required) else null,
            destinationError = when {
                !isTransfer -> null
                destinationId == null -> uiText(R.string.error_destination_required)
                destinationId == state.sourceWalletId -> uiText(R.string.error_destination_same)
                else -> null
            },
            // Nothing to convert yet: the amount's own error says what is missing
            receivedError = (received as? MoneyParser.Result.Error)
                ?.takeUnless { state.receivedInput == null && amount is MoneyParser.Result.Error }
                ?.toUiText(state.destinationWallet.decimals),
            feeError = (fee as? MoneyParser.Result.Error)?.toUiText(decimals),
            instalmentsError = state.checkInstalments()
        ).checkSharing().checkParts()
        val spent = checked.spent
        val hasPayer = state.sourceWalletId != null || state.isPaidByOther
        if (checked.hasErrors || amount !is MoneyParser.Result.Ok || spent == null || fee !is MoneyParser.Result.Ok || !hasPayer) {
            _uiState.value = checked
            return
        }

        val parts = state.readParts()
        val categoryId = if (isTransfer) {
            // A settlement stays a settlement
            existing?.categoryId?.takeIf { it == SystemCategories.SETTLEMENT } ?: SystemCategories.TRANSFER
        } else {
            parts.firstOrNull()?.categoryId ?: state.categoryId ?: DefaultCategories.otherFor(state.type)
        }
        // A form that has been open for a while is still about today
        val timestamp = if (existing == null && !state.byHand.date) System.currentTimeMillis() else state.timestamp
        val arrived = (received as? MoneyParser.Result.Ok)?.value
        val isFound = state.foundInWalletId != null && state.foundInWalletId == state.sourceWalletId
        val entered = (existing ?: emptyTransaction(state.recordId).copy(isChecked = isFound)).copy(
            amount = spent,
            sharedTotal = amount.value.takeIf { state.shared != null },
            type = state.type,
            // Of a split transaction with one part only its note would be lost
            description = if (parts.size == 1) withNote(description, parts.single().description) else description,
            categoryId = categoryId,
            parts = if (parts.size > 1) parts else emptyList(),
            fromWalletId = state.sourceWalletId.takeIf { state.type != TransactionType.INCOME && !state.isPaidByOther },
            toWalletId = when (state.type) {
                TransactionType.INCOME -> state.sourceWalletId
                TransactionType.TRANSFER -> destinationId
                TransactionType.EXPENSE -> null
            },
            timestamp = timestamp,
            // A debt is a transfer; it stops being one if the type changes
            isDebt = state.isDebt && isTransfer && state.isBetweenEverydayWallets,
            destinationAmount = arrived,
            tags = state.tags,
            debitCardId = state.debitCardToSave.takeUnless { state.isPaidByOther }
        ).let { if (state.isPaidByOther) it.copy(originalCurrency = state.currencyCode ?: it.originalCurrency) else it }

        _uiState.value = checked.copy(isSaving = true, timestamp = timestamp)
        val months = state.instalmentMonths
        if (months != null) {
            buyInInstalments(entered, months, decimals)
            return
        }
        if (entered.sharedTotal != null || existing?.sharedTotal != null) {
            saveShared(existing, entered, checked)
            return
        }
        val answers = interest.takeIf { existing == null }
            ?.let { (accountId, day) -> AnsweredInterest(accountId, day, state.allWallets.find { it.id == accountId }?.interestSettledUntil) }
        viewModelScope.launch {
            // For undoing it: what is stored now, not what was there when the form was opened
            val previous = existing?.let { storedNow(it) }
            val previousFee = previous?.let { resultOf { findFeeOf(it) }.getOrNull() }
            // Zero takes one away, and is only said about a transfer that has one
            val cost = fee.value.takeIf { it.signum() > 0 || previousFee != null }
            val result = if (existing == null) {
                addTransactionUseCase(entered, cost, answers)
            } else {
                updateTransactionUseCase(existing, entered, cost, arrived)
            }
            result.fold(
                onSuccess = {
                    savedEntries.announce(
                        text = savedEntryText(
                            entered, state.findCategory(entered.categoryId), state.sourceWallet, state.allWallets.find { it.id == destinationId },
                            entered.parts.map { state.findCategory(it.categoryId) }
                        ),
                        entry = SavedEntry(storedNow(entered), previous, previousFee, answers)
                    )
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.transaction_save_failed)) }
                }
            )
        }
    }

    /** An expense that is shared, or was until now. Its debts are saved with it. */
    private fun saveShared(existing: Transaction?, entered: Transaction, state: AddTransactionUiState) {
        // The message that offers to undo it outlives this form
        val useCase = sharedExpense
        viewModelScope.launch {
            useCase.save(existing, entered, state.readSharing()).fold(
                onSuccess = { saved ->
                    val text = savedEntryText(
                        entered, state.findCategory(entered.categoryId), state.sourceWallet, destination = null,
                        partCategories = entered.parts.map { state.findCategory(it.categoryId) }, unit = state.unit
                    )
                    savedEntries.announce(text, Undo(R.string.entry_undo_failed) { useCase.undo(saved).isSuccess })
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.transaction_save_failed)) } }
            )
        }
    }

    private fun buyInInstalments(purchase: Transaction, months: Int, decimals: Int) {
        // The message that offers to undo it outlives this form
        val useCase = instalmentsUseCase
        viewModelScope.launch {
            useCase.buy(purchase, months, decimals, System.currentTimeMillis()).fold(
                onSuccess = { saved ->
                    val price = UiText.Money(purchase.amount, _uiState.value.sourceWallet?.unit ?: MoneyUnit.ofCode(purchase.originalCurrency))
                    savedEntries.announce(uiText(R.string.card_instalments_saved, price), Undo(R.string.entry_undo_failed) { useCase.undoBuy(saved).isSuccess })
                    _uiState.update { it.copy(isSaving = false, isSaved = true) }
                },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, message = e.toUiText(R.string.transaction_save_failed)) } }
            )
        }
    }

    /** The wallet whose currency the amount is in. */
    private val Transaction.sourceId: String? get() = if (type == TransactionType.INCOME) toWalletId else fromWalletId

    /** A stored amount the way it stands in the field. */
    private fun amountText(amount: BigDecimal, wallet: Wallet?): String = MoneyFormatter.plain(amount, wallet.decimals)

    private suspend fun storedNow(transaction: Transaction): Transaction =
        resultOf { getTransactionByIdUseCase(transaction.id) }.getOrNull() ?: transaction

    private fun emptyTransaction(id: String) = Transaction(
        id = id,
        amount = BigDecimal.ZERO,
        type = TransactionType.EXPENSE,
        description = "",
        categoryId = "",
        fromWalletId = null,
        toWalletId = null
    )

    private fun newId() = UUID.randomUUID().toString()

    private companion object {
        const val TAG = "AddTransactionViewModel"

        // Names of what is kept while the app is closed. The first one is also known to the photos
        const val ID = "id"
        const val IS_NEW = "new"
        const val BY_HAND = "by_hand"
        const val NEW_CATEGORY_FOR = "category_for"
    }
}

/** The form for another [type], without what only belongs to the one it had. */
internal fun AddTransactionUiState.withType(type: TransactionType): AddTransactionUiState {
    if (type == this.type) return this
    // Categories belong to a type, so the choice does not carry over
    val changed = copy(
        type = type,
        categoryId = null,
        parts = parts.map { part -> part.copy(categoryId = null, categoryError = null, amountError = null) },
        splitError = null,
        byHand = byHand.copy(category = false),
        chosenSuggestion = null,
        descriptionError = null,
        destinationError = null,
        receivedError = null,
        feeError = null
    ).withPayingWallet()
    // Nor does a savings wallet, which only a transfer can take from
    val withWallet = if (changed.sourceWallet == null || changed.sourceWallet in changed.sourceWallets) changed else changed.withLastWallet()
    // The usual card is for buying. Money that comes in or is moved seldom has to do with one
    return if (byHand.card || isEditMode) withWallet else withWallet.copy(debitCardId = withWallet.usualDebitCardId)
}

internal fun AddTransactionUiState.withLastWallet(): AddTransactionUiState {
    // What went into savings last says nothing about where the next expense comes from
    val last = habits?.lastIn(sourceWallets.filter { it.isEveryday }.map { it.id }.toSet())?.walletId ?: habits?.lastWalletId
    val wallet = sourceWallets.find { it.id == last } ?: sourceWallets.firstOrNull()
    val changed = copy(sourceWalletId = wallet?.id, receivedInput = null, receivedRate = null, byHand = byHand.copy(wallet = false, card = false))
    return changed.copy(debitCardId = changed.usualDebitCardId)
}

/** The card that was used last for the wallet that the form has by itself. Only for an expense: nothing else is mostly paid with it. */
private val AddTransactionUiState.usualDebitCardId: String?
    get() = habits?.lastIn(setOfNotNull(sourceWalletId))?.debitCardId?.takeIf { type == TransactionType.EXPENSE && !byHand.wallet }

/** With only what the user has set by hand. What a suggestion or an earlier entry has filled in is gone. */
internal fun AddTransactionUiState.withoutSuggestion(): AddTransactionUiState {
    val own = copy(
        amount = if (byHand.amount) amount else "",
        description = if (byHand.description) description else "",
        categoryId = categoryId.takeIf { byHand.category },
        chosenSuggestion = null
    )
    return if (byHand.wallet) own else own.withLastWallet()
}

/**
 * What the user has set on the form themselves. A suggestion leaves it alone, and may replace
 * what an earlier suggestion has filled in.
 */
data class ByHand(
    val amount: Boolean = false,
    val description: Boolean = false,
    val category: Boolean = false,
    /** Chosen, or the wallet the form was opened from. */
    val wallet: Boolean = false,
    val date: Boolean = false,
    /** The debit card, also one that the app was told to begin with. */
    val card: Boolean = false
) {
    fun toText(): String = listOf(amount, description, category, wallet, date, card).joinToString("") { if (it) "1" else "0" }

    companion object {
        fun fromText(text: String): ByHand {
            fun at(place: Int) = text.getOrNull(place) == '1'
            return ByHand(amount = at(0), description = at(1), category = at(2), wallet = at(3), date = at(4), card = at(5))
        }
    }
}

/** An earlier entry the form offers to take over. */
data class EntrySuggestion(
    val entry: PastEntry,
    /** Null when it can no longer be chosen. */
    val category: Category?,
    /** Null when it can no longer be used. */
    val wallet: Wallet?
)

data class AddTransactionUiState(
    /** The id of the edited transaction, or the one that the new transaction gets. */
    val recordId: String = "",
    val isEditMode: Boolean = false,
    /** The row being edited, exactly as it was loaded. */
    val stored: Transaction? = null,
    /** What it cost, if it is a transfer. */
    val storedFee: Transaction? = null,
    val type: TransactionType = TransactionType.EXPENSE,
    /** The amount as plain text, see [MoneyParser.parsePlain]. */
    val amount: String = "",
    val description: String = "",
    val categoryId: String? = null,
    /** When it is for several categories: at least two. They are kept while the type is a transfer, which has none. */
    val parts: List<PartInput> = emptyList(),
    /** Who else has a part of it. Only an expense is shared, see [shared]. */
    val sharing: SharingInput? = null,
    /** The debts of the edited transaction, as they were when it was loaded. */
    val storedDebts: List<PersonDebtWithPayments> = emptyList(),
    /** Everybody the user has debts with, to choose from. */
    val knownPeople: List<String> = emptyList(),
    /** The part that a category is being made for. */
    val newCategoryFor: Int? = null,
    /** Where a transfer goes. */
    val destinationWalletId: String? = null,
    /** What the user says has arrived in another currency, as plain text. Null while it follows the rate. */
    val receivedInput: String? = null,
    /** The one of two exchange rates that the user has tapped for it, instead of typing. */
    val receivedRate: RateChoice? = null,
    /** What it cost, as plain text. Mostly empty. */
    val fee: String = "",
    /** In how many months a purchase is paid, as typed. Null when it is paid at once. */
    val instalments: String? = null,
    val tags: List<String> = emptyList(),
    /** What the user is writing or saying to have the form filled in. Null while the field for it is closed. */
    val sentence: String? = null,
    /** Why the sentence cannot fill in this form. */
    val sentenceNote: UiText? = null,
    /** What a sentence has filled in. */
    val filledIn: FilledIn? = null,
    /** What a receipt says about it. */
    val receipt: ReceiptOnForm? = null,
    val timestamp: Long = System.currentTimeMillis(),
    /** The categories that can be chosen for [type]. */
    val categories: List<Category> = emptyList(),
    val allWallets: List<Wallet> = emptyList(),
    /** For the rate between two wallets. */
    val currencies: List<Currency> = emptyList(),
    val areWalletsLoaded: Boolean = false,
    /** The wallet money comes from (or goes into, for income). */
    val sourceWalletId: String? = null,
    /** With the deleted ones, which an earlier transaction can still name. */
    val allDebitCards: List<DebitCard> = emptyList(),
    /** What it was paid with, see [debitCard]. */
    val debitCardId: String? = null,
    /** The wallet at whose bank a new transaction was found: there it is ticked from the start. */
    val foundInWalletId: String? = null,
    val byHand: ByHand = ByHand(),
    /** What the user usually writes down; null until it has been worked out. */
    val habits: EntryHabits? = EntryHabits.NONE,
    /** The suggestion that was taken over last. */
    val chosenSuggestion: PastEntry? = null,
    /** Earlier descriptions that go with the one being typed. */
    val matches: List<EntrySuggestion> = emptyList(),
    /** The category of the edited transaction, which may be one that can't be chosen: deleted, or the app's own. */
    val storedCategory: Category? = null,
    /** The same for the parts of the edited transaction. */
    val storedPartCategories: List<Category> = emptyList(),
    /** The transfer is a debt, to be settled later. */
    val isDebt: Boolean = false,
    /** The transaction being edited can be the start of a new one. */
    val canBeRepeated: Boolean = false,
    val hasPhotos: Boolean = false,
    val amountError: UiText? = null,
    val descriptionError: UiText? = null,
    val destinationError: UiText? = null,
    val receivedError: UiText? = null,
    val feeError: UiText? = null,
    val instalmentsError: UiText? = null,
    /** The parts do not make up the amount. */
    val splitError: UiText? = null,
    /** The bill can't be divided like this. */
    val sharingError: UiText? = null,
    /** Loading the transaction to edit or to repeat. */
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** The transaction to edit could not be loaded; the form is not shown. */
    val loadError: UiText? = null,
    /** One-off message for a snackbar, e.g. a refused save. */
    val message: UiText? = null
) {
    /** Looked up among all wallets: an earlier transaction may have one that is no longer offered. */
    val sourceWallet: Wallet? get() = allWallets.find { it.id == sourceWalletId }

    /** The card of the wallet that is chosen. A new transaction has none that is not used any more. */
    val debitCard: DebitCard?
        get() = allDebitCards.find { it.id == debitCardId && it.walletId == sourceWalletId && (isEditMode && stored?.debitCardId == it.id || it.isUsable) }

    /** The stored one also stays as long as the cards have not been read. Otherwise it would be lost without a word. */
    internal val debitCardToSave: String?
        get() = debitCard?.id ?: debitCardId?.takeIf { it == stored?.debitCardId && sourceWalletId == stored.debitCardWalletId }

    /** The cards to choose from, which stand below their accounts. */
    val debitCards: List<DebitCard>
        get() {
            val accounts = allWallets.filter { it.canHaveDebitCards }.map { it.id }.toSet()
            return allDebitCards.filter { it.isUsable && it.walletId in accounts || it.id == debitCard?.id }
        }

    /** The wallets to choose from. Money only gets into savings, and out again, by a transfer. */
    val sourceWallets: List<Wallet>
        get() = if (type == TransactionType.TRANSFER) allWallets.forTransfers() else allWallets.everyday()

    /** The wallets a transfer can go to. */
    val otherWallets: List<Wallet> get() = allWallets.forTransfers().filter { it.id != sourceWalletId }

    /** With two wallets there is nothing to choose. */
    val destinationWallet: Wallet?
        get() = if (destinationWalletId == null) {
            otherWallets.singleOrNull()
        } else {
            allWallets.find { it.id == destinationWalletId && it.id != sourceWalletId }
        }

    /** There is nowhere to put a transaction yet. */
    val needsWallet: Boolean get() = !isEditMode && areWalletsLoaded && sourceWallets.isEmpty()

    /** Null when nothing is chosen. */
    val selectedCategory: Category?
        get() = categories.find { it.id == categoryId } ?: storedCategory?.takeIf { it.id == categoryId }

    /** The categories to have as buttons: those that are used most, and always the chosen one. */
    val quickCategories: List<Category>
        get() {
            val favourites = habits?.favourites(categories).orEmpty()
            val chosen = selectedCategory?.takeIf { it !in favourites } ?: return favourites
            return favourites.take(EntryHabits.FAVOURITES - 1) + chosen
        }

    /** What to offer as long as nothing has been typed. */
    val suggestions: List<EntrySuggestion>
        get() = if (isEditMode || type == TransactionType.TRANSFER || byHand.amount || byHand.description) {
            emptyList()
        } else {
            habits?.suggestions(type, walletId = sourceWalletId.takeIf { byHand.wallet }).orEmpty()
                .mapNotNull(::suggestionFrom)
                .filter { it.wallet != null }
        }

    /** [entry] with what the form knows about it. Null when there would be nothing to call it by. */
    fun suggestionFrom(entry: PastEntry): EntrySuggestion? {
        val category = categories.find { it.id == entry.categoryId }
        if (entry.description.isBlank() && category == null) return null
        return EntrySuggestion(entry, category, sourceWallets.find { it.id == entry.walletId })
    }

    /**
     * Whether choosing [suggestion] fills in its amount: not over one that was typed, and not in
     * another currency, where the same number is another amount.
     */
    fun takesAmountOf(suggestion: EntrySuggestion): Boolean {
        val wallet = if (byHand.wallet) sourceWallet else suggestion.wallet
        return !byHand.amount && wallet != null && wallet.currency == suggestion.wallet?.currency
    }

    /** A debt needs a description; anything else can do without. */
    val descriptionRequired: Boolean get() = isDebt && type == TransactionType.TRANSFER && isBetweenEverydayWallets

    val hasErrors: Boolean
        get() = listOfNotNull(amountError, descriptionError, destinationError, receivedError, feeError, instalmentsError, sharingError).isNotEmpty() ||
            hasPartErrors || shared?.friends.orEmpty().any { it.amountError != null }
}

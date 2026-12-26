package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.cards.InstalmentOption
import com.youssefsolh.personalwallet.presentation.entry.CategoryFields
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.entry.DebtSwitch
import com.youssefsolh.personalwallet.presentation.entry.EntryKeyboard
import com.youssefsolh.personalwallet.presentation.entry.FilledInCard
import com.youssefsolh.personalwallet.presentation.entry.PreparedEntry
import com.youssefsolh.personalwallet.presentation.entry.ReceiptActions
import com.youssefsolh.personalwallet.presentation.entry.ReceiptLine
import com.youssefsolh.personalwallet.presentation.entry.SentenceActions
import com.youssefsolh.personalwallet.presentation.entry.SentenceChip
import com.youssefsolh.personalwallet.presentation.entry.SentenceField
import com.youssefsolh.personalwallet.presentation.entry.SharingActions
import com.youssefsolh.personalwallet.presentation.entry.SharingFields
import com.youssefsolh.personalwallet.presentation.entry.SplitActions
import com.youssefsolh.personalwallet.presentation.entry.isPaidByOther
import com.youssefsolh.personalwallet.presentation.entry.shared
import com.youssefsolh.personalwallet.presentation.entry.unit
import com.youssefsolh.personalwallet.presentation.entry.SuggestionChips
import com.youssefsolh.personalwallet.presentation.entry.TransferFields
import com.youssefsolh.personalwallet.presentation.entry.TypeTitle
import com.youssefsolh.personalwallet.presentation.entry.WalletAndDay
import com.youssefsolh.personalwallet.presentation.entry.canBeDebt
import com.youssefsolh.personalwallet.presentation.entry.offersSentence
import com.youssefsolh.personalwallet.presentation.entry.rememberEntryKeyboard
import com.youssefsolh.personalwallet.presentation.entry.rememberSentenceWording
import com.youssefsolh.personalwallet.presentation.guide.GuidePlace
import com.youssefsolh.personalwallet.presentation.guide.GuideReady
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.LocalGuideTargets
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotos
import com.youssefsolh.personalwallet.presentation.tags.EntryTags
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FORM_WIDTH
import com.youssefsolh.personalwallet.presentation.ui.common.FormProblems
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.GoOnWhenSaved
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.LocalFormProblems
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SaveButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.TypeSelector
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formBarHeight
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.stayWhileSaving
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.EntrySuggestion

/** What the transaction form can ask for, beyond going to another screen. */
class AddTransactionActions(
    val onTypeSelected: (TransactionType) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onWalletSelected: (Wallet, DebitCard?) -> Unit = { _, _ -> },
    val onDestinationSelected: (Wallet) -> Unit = {},
    val onReceivedChanged: (String) -> Unit = {},
    val onFeeChanged: (String) -> Unit = {},
    val onDebtToggled: (Boolean) -> Unit = {},
    val onInstalmentsChanged: (months: String?) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSuggestionChosen: (EntrySuggestion) -> Unit = {},
    val onMatchChosen: (EntrySuggestion) -> Unit = {},
    val onRepeat: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val split: SplitActions = SplitActions(),
    val sharing: SharingActions = SharingActions(),
    val sentence: SentenceActions = SentenceActions(),
    val receipt: ReceiptActions = ReceiptActions()
)

/**
 * Adds a transaction: an empty one, for [type] and the wallet it was opened from, or a copy of
 * [repeatId]. With a [transactionId] it edits that one. [foundAmount] is one the bank has and the wallet has not.
 * [photos] shows the pictures of the record with that id.
 */
@Composable
fun AddTransactionScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAddCategory: (type: TransactionType, name: String) -> Unit,
    onNavigateToAddWallet: () -> Unit,
    walletId: String? = null,
    type: TransactionType? = null,
    repeatId: String? = null,
    transactionId: String? = null,
    foundAmount: String? = null,
    prepared: PreparedEntry? = null,
    newCategoryId: String? = null,
    onNewCategoryUsed: () -> Unit = {},
    onUntouchedChanged: (Boolean) -> Unit = {},
    viewModel: AddTransactionViewModel = hiltViewModel(),
    photos: @Composable (recordId: String) -> Unit = { recordId ->
        RecordPhotos(
            recordId,
            Modifier.padding(horizontal = 16.dp),
            onHasPhotosChanged = viewModel::onHasPhotosChanged,
            onPictureRead = viewModel.receipt.onPictureRead
        )
    }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnUntouchedChanged by rememberUpdatedState(onUntouchedChanged)

    LaunchedEffect(viewModel) { viewModel.start(walletId, type, repeatId, transactionId, foundAmount, prepared) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    LaunchedEffect(newCategoryId) {
        if (newCategoryId != null) {
            viewModel.onCategoryCreated(newCategoryId)
            onNewCategoryUsed()
        }
    }
    LaunchedEffect(viewModel) { viewModel.isUntouched.collect { currentOnUntouchedChanged(it) } }
    GoOnWhenSaved(state.isSaved, onNavigateBack)

    val actions = remember(viewModel) {
        AddTransactionActions(
            onTypeSelected = viewModel::onTypeSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onCategorySelected = viewModel::onCategorySelected,
            onWalletSelected = viewModel::onPaidWith,
            onDestinationSelected = viewModel::onDestinationSelected,
            onReceivedChanged = viewModel::onReceivedChanged,
            onFeeChanged = viewModel::onFeeChanged,
            onDebtToggled = viewModel::onDebtToggled,
            onInstalmentsChanged = viewModel::onInstalmentsChanged,
            onDatePicked = viewModel::onDatePicked,
            onSuggestionChosen = viewModel::onSuggestionChosen,
            onMatchChosen = viewModel::onMatchChosen,
            onRepeat = viewModel::repeat,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage,
            split = viewModel.split,
            sharing = viewModel.sharing,
            sentence = viewModel.sentence,
            receipt = viewModel.receipt
        )
    }

    // Until start() has run the state does not know what it is for; show the right form from the first frame
    val shown = if (state.recordId.isEmpty()) {
        state.copy(
            type = type ?: state.type,
            isEditMode = transactionId != null,
            isLoading = transactionId != null || repeatId != null
        )
    } else {
        state
    }
    AddTransactionContent(
        state = shown,
        actions = actions,
        onNavigateBack = askBeforeLeaving(hasChanges, onNavigateBack),
        onNavigateToAddCategory = { name -> onNavigateToAddCategory(shown.type, name) },
        onNavigateToAddWallet = onNavigateToAddWallet,
        tags = { onOpen -> EntryTags(shown.tags, viewModel::onTagsChanged, onOpen, Modifier.padding(horizontal = 16.dp)) },
        photos = { if (shown.recordId.isNotEmpty()) photos(shown.recordId) }
    )
}

/** The form, drawn from state alone. [photos] is the place for the pictures that belong to the transaction. */
@Composable
fun AddTransactionContent(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    onNavigateBack: () -> Unit,
    onNavigateToAddCategory: (name: String) -> Unit,
    onNavigateToAddWallet: () -> Unit = {},
    tags: @Composable (onOpen: () -> Unit) -> Unit = {},
    photos: @Composable () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    // For which part of a transaction in several categories
    var choosingFor by rememberSaveable { mutableStateOf<Int?>(null) }
    val part = choosingFor?.let { state.parts.getOrNull(it) }
    // Both are kept here, so that the form is as it was after the page with the categories
    val scroll = rememberScrollState()
    val keyboard = rememberEntryKeyboard(opens = !state.isEditMode)

    if (choosingCategory) {
        CategoryPage(
            categories = state.categories,
            selectedId = if (part == null) state.categoryId else part.categoryId,
            use = state.habits?.categoryUse.orEmpty(),
            onSelected = { category ->
                choosingCategory = false
                choosingFor?.let { actions.split.onCategorySelected(it, category) } ?: actions.onCategorySelected(category)
            },
            onAddCategory = { name ->
                choosingCategory = false
                actions.split.onNewCategory(choosingFor)
                onNavigateToAddCategory(name)
            },
            onClose = { choosingCategory = false }
        )
    } else {
        EntryForm(
            state = state,
            actions = actions,
            scroll = scroll,
            keyboard = keyboard,
            snackbarHostState = snackbarHostState,
            onNavigateBack = onNavigateBack,
            onChooseCategory = { place ->
                choosingFor = place
                choosingCategory = true
            },
            onAddWallet = onNavigateToAddWallet,
            tags = tags,
            photos = photos
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryForm(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    scroll: ScrollState,
    keyboard: EntryKeyboard,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onChooseCategory: (part: Int?) -> Unit,
    onAddWallet: () -> Unit,
    tags: @Composable (onOpen: () -> Unit) -> Unit,
    photos: @Composable () -> Unit
) {
    val showsForm = state.loadError == null && !state.isLoading && !state.needsWallet
    // The categories come a little later than the rest
    if (!state.isLoading && (state.habits != null || !showsForm)) GuideReady(GuidePlace.ENTRY)
    val problems = remember { FormProblems() }
    val guide = LocalGuideTargets.current
    val onSave = {
        problems.onTryToSave()
        guide?.onTriedToSave()
        actions.onSave()
    }
    val leave = stayWhileSaving(state.isSaving || state.isSaved, onNavigateBack)
    val name = stringResource(if (state.isEditMode) R.string.edit_transaction_title else R.string.add_transaction_title)
    Scaffold(
        modifier = Modifier.semantics { paneTitle = name },
        topBar = {
            TopAppBar(
                title = {
                    if (state.isEditMode) {
                        Text(
                            text = name,
                            // Next to the button there is little room: a longer title gets two smaller lines
                            style = if (name.length > LONG_TITLE) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        TypeTitle(selected = state.type, onSelected = actions.onTypeSelected, onOpen = keyboard::stepAside)
                    }
                },
                navigationIcon = {
                    BackButton {
                        // If the form asks before it closes, the keyboard comes back after the answer
                        keyboard.stepAside()
                        leave()
                    }
                },
                actions = {
                    if (showsForm) {
                        SaveButton(
                            onClick = onSave,
                            busy = state.isSaving || state.isSaved,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .guideTarget(GuideTarget.SAVE_ENTRY, done = true.takeIf { state.isSaved })
                        )
                    }
                },
                expandedHeight = formBarHeight()
            )
        },
        // Above the keyboard, which is usually up. The scaffold has made room for the navigation bar already
        snackbarHost = {
            SnackbarHost(snackbarHostState, Modifier.consumeWindowInsets(WindowInsets.navigationBars).imePadding())
        }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.needsWallet -> EmptyState(
                icon = R.drawable.symbol_account_balance_wallet,
                title = stringResource(R.string.entry_no_wallet_title),
                message = stringResource(R.string.entry_no_wallet_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()),
                action = { Button(onClick = onAddWallet) { Text(stringResource(R.string.add_wallet_title)) } }
            )

            else -> CompositionLocalProvider(LocalFormProblems provides problems) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        .imePadding()
                        .onFocusChanged { keyboard.isInField = it.hasFocus }
                        .verticalScroll(scroll)
                        .inTheMiddle(FORM_WIDTH)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(GAP)
                ) {
                    EntryFields(state, actions, keyboard, scroll::viewportSize, onChooseCategory, onAddWallet, onSave)
                    tags(keyboard::stepAside)
                    Box(Modifier.padding(top = 8.dp)) { photos() }
                    if (state.receipt?.isPicture == true) ReceiptLine(state, actions.receipt, Modifier.padding(horizontal = 16.dp))
                    if (state.isEditMode && state.canBeRepeated) RepeatButton(actions.onRepeat)
                    keyboard.Effect()
                }
            }
        }
    }
}

private const val LONG_TITLE = 16

/** Between the parts of the form. */
private val GAP = 4.dp

/**
 * The fields in the order in which they matter. With the keyboard up a small phone has room for
 * the first few: how much, from where, and on what.
 */
@Composable
private fun ColumnScope.EntryFields(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    keyboard: EntryKeyboard,
    visibleHeight: () -> Int,
    onChooseCategory: (part: Int?) -> Unit,
    onAddWallet: () -> Unit,
    onSave: () -> Unit
) {
    val isTransfer = state.type == TransactionType.TRANSFER
    val sides = Modifier.padding(horizontal = 16.dp)
    var choosingDay by rememberSaveable { mutableStateOf(false) }

    if (state.isEditMode) {
        Column(sides) { TypeSelector(selected = state.type, onSelected = actions.onTypeSelected) }
    }
    val wording = rememberSentenceWording()
    if (wording != null && state.sentence != null) SentenceField(state, actions.sentence, wording, sides)
    // What the sentence left open is typed next. Otherwise the keyboard makes room to look at the form
    LaunchedEffect(state.filledIn) {
        if (state.filledIn == null) return@LaunchedEffect
        if (state.amount.isEmpty()) keyboard.amountField.requestFocus() else keyboard.putAway()
    }
    AmountField(
        value = state.amount,
        onValueChange = actions.onAmountChanged,
        label = stringResource(R.string.transaction_amount_label),
        modifier = sides.guideTarget(GuideTarget.AMOUNT, done = state.amount.ifEmpty { null }).focusRequester(keyboard.amountField),
        unit = state.unit,
        error = state.amountError,
        onDone = onSave
    )

    if (state.receipt?.isPicture == false) ReceiptLine(state, actions.receipt, sides)
    if (state.filledIn != null) FilledInCard(state, actions.sentence.onUndo, sides)

    val suggestions = remember(state) { state.suggestions }
    val offersSentence = wording != null && state.offersSentence
    AnimatedVisibility(visible = (state.sentence == null || wording == null) && (suggestions.isNotEmpty() || offersSentence)) {
        SuggestionChips(
            suggestions = suggestions,
            showsAmount = state::takesAmountOf,
            onChosen = actions.onSuggestionChosen,
            chosen = state.chosenSuggestion,
            first = if (offersSentence) {
                { Box(Modifier.guideTarget(GuideTarget.SENTENCE)) { SentenceChip(actions.sentence.onOpen) } }
            } else {
                null
            }
        )
    }

    WalletAndDay(
        wallet = state.sourceWallet,
        // Not when somebody else has paid
        wallets = state.sourceWallets.takeUnless { isTransfer || state.isPaidByOther },
        timestamp = state.timestamp,
        onWalletSelected = actions.onWalletSelected,
        card = state.debitCard,
        cards = state.debitCards,
        onChooseDay = {
            keyboard.stepAside()
            choosingDay = true
        },
        modifier = sides,
        onOpen = keyboard::stepAside
    )

    if (isTransfer) {
        TransferFields(state, actions, onAddWallet, onSave, sides)
    } else if (state.categories.isNotEmpty() && state.habits != null) {
        CategoryFields(state, actions, onChooseCategory, onSave, sides)
    }

    DescriptionField(state, actions, visibleHeight, onSave)
    // Either in parts by friends or in parts by month
    if (state.shared == null) InstalmentOption(state, actions.onInstalmentsChanged, onSave, sides.padding(top = 8.dp))
    SharingFields(state, actions.sharing, onSave, sides)
    if (state.canBeDebt) DebtSwitch(state.isDebt, actions.onDebtToggled, sides.padding(top = 8.dp))

    if (choosingDay) {
        DayPickerDialog(
            initial = state.timestamp,
            onPicked = actions.onDatePicked,
            onDismiss = { choosingDay = false }
        )
    }
}

/** The description, and below it earlier ones that go with what is being typed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DescriptionField(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    visibleHeight: () -> Int,
    onSave: () -> Unit
) {
    val inView = remember { BringIntoViewRequester() }
    val gap = with(LocalDensity.current) { GAP.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // The field alone stays above the keyboard by itself; what appears below it does not
    LaunchedEffect(state.matches) {
        if (state.matches.isEmpty()) return@LaunchedEffect
        // By then it has been measured with them
        withFrameNanos { }
        // On a phone held sideways there is no room for both. Then it is the field that has to be seen, with
        // the gap above it: that one closes when the suggestions at the top have gone
        inView.bringIntoView(Rect(0f, -gap, size.width.toFloat(), minOf(size.height.toFloat(), visibleHeight() - gap)))
    }
    Column(modifier = Modifier.bringIntoViewRequester(inView).onSizeChanged { size = it }) {
        FormTextField(
            value = state.description,
            onValueChange = actions.onDescriptionChanged,
            label = stringResource(
                if (state.descriptionRequired) {
                    R.string.transaction_description_label
                } else {
                    R.string.transaction_description_optional_label
                }
            ),
            placeholder = stringResource(
                if (state.type == TransactionType.TRANSFER) R.string.transfer_description_hint else R.string.transaction_description_hint
            ),
            modifier = Modifier.padding(horizontal = 16.dp),
            error = state.descriptionError,
            onDone = onSave
        )
        if (state.matches.isNotEmpty()) {
            SuggestionChips(suggestions = state.matches, showsAmount = state::takesAmountOf, onChosen = actions.onMatchChosen)
        }
    }
}

@Composable
private fun RepeatButton(onClick: () -> Unit) {
    QuietButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 48.dp)
    ) {
        Icon(painterResource(R.drawable.symbol_replay), contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(stringResource(R.string.action_repeat))
    }
}

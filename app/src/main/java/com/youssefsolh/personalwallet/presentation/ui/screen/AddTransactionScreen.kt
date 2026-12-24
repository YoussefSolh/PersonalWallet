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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.entry.CategoryButtons
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.entry.EntryKeyboard
import com.youssefsolh.personalwallet.presentation.entry.SuggestionChips
import com.youssefsolh.personalwallet.presentation.entry.TypeTitle
import com.youssefsolh.personalwallet.presentation.entry.WalletAndDay
import com.youssefsolh.personalwallet.presentation.entry.rememberEntryKeyboard
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotos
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
import com.youssefsolh.personalwallet.presentation.ui.common.SaveButton
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.TypeSelector
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.askBeforeLeaving
import com.youssefsolh.personalwallet.presentation.ui.common.formBarHeight
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem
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
    val onWalletSelected: (Wallet) -> Unit = {},
    val onDestinationSelected: (Wallet) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSuggestionChosen: (EntrySuggestion) -> Unit = {},
    val onMatchChosen: (EntrySuggestion) -> Unit = {},
    val onRepeat: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/**
 * Adds a transaction: an empty one, for [type] and the wallet it was opened from, or a copy of
 * [repeatId]. With a [transactionId] it edits that one. [photos] shows the pictures of the record with that id.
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
    newCategoryId: String? = null,
    onNewCategoryUsed: () -> Unit = {},
    onUntouchedChanged: (Boolean) -> Unit = {},
    viewModel: AddTransactionViewModel = hiltViewModel(),
    photos: @Composable (recordId: String) -> Unit = { recordId ->
        RecordPhotos(recordId, Modifier.padding(horizontal = 16.dp), onHasPhotosChanged = viewModel::onHasPhotosChanged)
    }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle(initialValue = false)
    val currentOnUntouchedChanged by rememberUpdatedState(onUntouchedChanged)

    LaunchedEffect(viewModel) { viewModel.start(walletId, type, repeatId, transactionId) }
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
            onWalletSelected = viewModel::onWalletSelected,
            onDestinationSelected = viewModel::onDestinationSelected,
            onDatePicked = viewModel::onDatePicked,
            onSuggestionChosen = viewModel::onSuggestionChosen,
            onMatchChosen = viewModel::onMatchChosen,
            onRepeat = viewModel::repeat,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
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
    photos: @Composable () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    // Both are kept here, so that the form is as it was after the page with the categories
    val scroll = rememberScrollState()
    val keyboard = rememberEntryKeyboard(opens = !state.isEditMode)

    if (choosingCategory) {
        CategoryPage(
            categories = state.categories,
            selectedId = state.categoryId,
            use = state.habits?.categoryUse.orEmpty(),
            onSelected = { category ->
                choosingCategory = false
                actions.onCategorySelected(category)
            },
            onAddCategory = { name ->
                choosingCategory = false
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
            onMoreCategories = { choosingCategory = true },
            onAddWallet = onNavigateToAddWallet,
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
    onMoreCategories: () -> Unit,
    onAddWallet: () -> Unit,
    photos: @Composable () -> Unit
) {
    val showsForm = state.loadError == null && !state.isLoading && !state.needsWallet
    val problems = remember { FormProblems() }
    val onSave = {
        problems.onTryToSave()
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
                            modifier = Modifier.padding(horizontal = 8.dp)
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
                icon = Icons.Default.AccountBalanceWallet,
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
                    EntryFields(state, actions, keyboard, scroll::viewportSize, onMoreCategories, onAddWallet, onSave)
                    Box(Modifier.padding(top = 8.dp)) { photos() }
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
    onMoreCategories: () -> Unit,
    onAddWallet: () -> Unit,
    onSave: () -> Unit
) {
    val isTransfer = state.type == TransactionType.TRANSFER
    val sides = Modifier.padding(horizontal = 16.dp)
    var choosingDay by rememberSaveable { mutableStateOf(false) }

    if (state.isEditMode) {
        Column(sides) { TypeSelector(selected = state.type, onSelected = actions.onTypeSelected) }
    }
    AmountField(
        value = state.amount,
        onValueChange = actions.onAmountChanged,
        label = stringResource(R.string.transaction_amount_label),
        modifier = sides.focusRequester(keyboard.amountField),
        unit = state.sourceWallet?.unit,
        error = state.amountError,
        onDone = onSave
    )

    val suggestions = remember(state) { state.suggestions }
    AnimatedVisibility(visible = suggestions.isNotEmpty()) {
        SuggestionChips(
            suggestions = suggestions,
            showsAmount = state::takesAmountOf,
            onChosen = actions.onSuggestionChosen,
            chosen = state.chosenSuggestion
        )
    }

    WalletAndDay(
        wallet = state.sourceWallet,
        wallets = state.sourceWallets.takeUnless { isTransfer },
        timestamp = state.timestamp,
        onWalletSelected = actions.onWalletSelected,
        onChooseDay = {
            keyboard.stepAside()
            choosingDay = true
        },
        modifier = sides,
        onOpen = keyboard::stepAside
    )

    if (isTransfer && state.otherWallets.isEmpty()) {
        SecondWalletMissing(state.destinationError, onAddWallet, sides)
    } else if (isTransfer) {
        TransferWallets(state, actions, sides)
    } else if (state.categories.isNotEmpty() && state.habits != null) {
        CategoryButtons(
            categories = remember(state.categories, state.habits, state.categoryId, state.storedCategory) { state.quickCategories },
            selectedId = state.categoryId,
            onSelected = actions.onCategorySelected,
            onMore = onMoreCategories,
            modifier = sides
        )
    }

    DescriptionField(state, actions, visibleHeight, onSave)

    if (choosingDay) {
        DayPickerDialog(
            initial = state.timestamp,
            onPicked = actions.onDatePicked,
            onDismiss = { choosingDay = false }
        )
    }
}

@Composable
private fun TransferWallets(state: AddTransactionUiState, actions: AddTransactionActions, modifier: Modifier) {
    WalletDropdown(
        label = stringResource(R.string.transfer_from_label),
        selected = state.sourceWallet,
        wallets = state.sourceWallets,
        onSelected = actions.onWalletSelected,
        modifier = modifier.fillMaxWidth()
    )
    WalletDropdown(
        label = stringResource(R.string.transaction_destination_label),
        selected = state.destinationWallet,
        wallets = state.otherWallets,
        onSelected = actions.onDestinationSelected,
        modifier = modifier.fillMaxWidth(),
        error = state.destinationError
    )
}

/** In place of the two wallets while there is only one. The form is as it was when the user comes back with another. */
@Composable
private fun SecondWalletMissing(error: UiText?, onAddWallet: () -> Unit, modifier: Modifier) {
    Column(modifier = modifier.showsProblem(error)) {
        Text(
            text = stringResource(R.string.transaction_no_other_wallets),
            // Red after trying to save without it
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(onClick = onAddWallet, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(stringResource(R.string.add_wallet_title))
        }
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
            placeholder = stringResource(R.string.transaction_description_hint),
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
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 48.dp)
    ) {
        Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(stringResource(R.string.action_repeat))
    }
}

package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionViewModel

/** What the transaction form can ask for, beyond going to another screen. */
class AddTransactionActions(
    val onTypeSelected: (TransactionType) -> Unit = {},
    val onAmountChanged: (String) -> Unit = {},
    val onDescriptionChanged: (String) -> Unit = {},
    val onCategorySelected: (Category) -> Unit = {},
    val onDestinationSelected: (Wallet) -> Unit = {},
    val onDatePicked: (pickerMillis: Long) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Adds a transaction to [walletId], or edits [transactionId] when one is given. */
@Composable
fun AddTransactionScreen(
    walletId: String,
    transactionId: String? = null,
    onNavigateBack: () -> Unit,
    onNavigateToAddCategory: () -> Unit,
    viewModel: AddTransactionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(walletId, transactionId) { viewModel.start(walletId, transactionId) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) currentOnNavigateBack()
    }

    val actions = remember(viewModel) {
        AddTransactionActions(
            onTypeSelected = viewModel::onTypeSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onDescriptionChanged = viewModel::onDescriptionChanged,
            onCategorySelected = viewModel::onCategorySelected,
            onDestinationSelected = viewModel::onDestinationSelected,
            onDatePicked = viewModel::onDatePicked,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }

    // Until start() has run the state does not know it is an edit; show the right title from the first frame
    val shown = if (transactionId != null && !state.isEditMode) state.copy(isEditMode = true, isLoading = true) else state
    AddTransactionContent(
        state = shown,
        actions = actions,
        onNavigateBack = onNavigateBack,
        onNavigateToAddCategory = onNavigateToAddCategory
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionContent(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    onNavigateBack: () -> Unit,
    onNavigateToAddCategory: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)

    var showCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.isEditMode) R.string.edit_transaction_title else R.string.add_transaction_title
                        )
                    )
                },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.sourceWallet?.let { wallet ->
                    Text(
                        text = stringResource(R.string.transaction_wallet, wallet.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionHeading(stringResource(R.string.transaction_type_label))
                TypeSelector(selected = state.type, onSelected = actions.onTypeSelected)
                Spacer(Modifier.height(4.dp))

                AmountField(
                    value = state.amount,
                    onValueChange = actions.onAmountChanged,
                    label = stringResource(R.string.transaction_amount_label),
                    currencySymbol = state.sourceWallet?.currencySymbol.orEmpty(),
                    error = state.amountError
                )

                if (state.type == TransactionType.TRANSFER) {
                    WalletDropdown(
                        label = stringResource(R.string.transaction_destination_label),
                        selected = state.destinationWallet,
                        wallets = state.otherWallets,
                        onSelected = actions.onDestinationSelected,
                        modifier = Modifier.fillMaxWidth(),
                        error = state.destinationError,
                        enabled = state.otherWallets.isNotEmpty()
                    )
                    if (state.otherWallets.isEmpty()) {
                        Text(
                            text = stringResource(R.string.transaction_no_other_wallets),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val category = state.selectedCategory
                    PickerField(
                        label = stringResource(R.string.transaction_category_label),
                        // A stored category that can't be picked (a built-in or deleted one) is still shown
                        value = category?.displayName()
                            ?: state.categoryId?.let { categoryDisplayName(it, null) },
                        placeholder = stringResource(R.string.transaction_category_select),
                        onClick = { showCategoryDialog = true },
                        error = state.categoryError,
                        leading = category?.let { chosen ->
                            { CategoryAvatar(icon = chosen.icon, colorHex = chosen.color, size = 36.dp) }
                        }
                    )
                }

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
                    error = state.descriptionError,
                    imeAction = ImeAction.Done
                )

                PickerField(
                    label = stringResource(R.string.transaction_date_label),
                    value = formatDate(state.timestamp),
                    placeholder = "",
                    onClick = { showDatePicker = true },
                    trailingIcon = Icons.Default.CalendarToday
                )

                Spacer(Modifier.height(8.dp))
                SubmitButton(
                    text = stringResource(
                        if (state.isEditMode) R.string.action_save_changes else R.string.add_transaction_submit
                    ),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isSaved
                )
            }
        }
    }

    if (showCategoryDialog) {
        CategoryDialog(
            categories = state.categories,
            selectedId = state.categoryId,
            onSelected = { category ->
                showCategoryDialog = false
                actions.onCategorySelected(category)
            },
            onAddCategory = {
                showCategoryDialog = false
                onNavigateToAddCategory()
            },
            onDismiss = { showCategoryDialog = false }
        )
    }

    if (showDatePicker) {
        // The picker works in UTC days; PickerDates converts to and from the device's time zone
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = PickerDates.toPickerMillis(state.timestamp)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let(actions.onDatePicked)
                        showDatePicker = false
                    }
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun TypeSelector(selected: TransactionType, onSelected: (TransactionType) -> Unit) {
    val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        types.forEachIndexed { index, type ->
            SegmentedButton(
                selected = selected == type,
                onClick = { onSelected(type) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = types.size)
            ) {
                Text(stringResource(type.labelRes()), maxLines = 1)
            }
        }
    }
}

@Composable
private fun CategoryDialog(
    categories: List<Category>,
    selectedId: String?,
    onSelected: (Category) -> Unit,
    onAddCategory: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_category_dialog_title)) },
        text = {
            LazyColumn(modifier = Modifier.selectableGroup()) {
                if (categories.isEmpty()) {
                    item { Text(stringResource(R.string.transaction_category_none)) }
                }
                items(categories, key = { it.id }) { category ->
                    val isSelected = category.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { onSelected(category) }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryAvatar(icon = category.icon, colorHex = category.color, size = 40.dp)
                        Text(
                            text = category.displayName(),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                item {
                    TextButton(onClick = onAddCategory, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.padding(start = 8.dp))
                        Text(stringResource(R.string.transaction_category_add))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

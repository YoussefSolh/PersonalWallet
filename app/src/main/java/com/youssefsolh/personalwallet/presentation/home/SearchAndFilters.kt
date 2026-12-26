package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionSums
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.domain.util.forTransfers
import com.youssefsolh.personalwallet.presentation.accounts.walletAndCard
import com.youssefsolh.personalwallet.presentation.compare.UncheckedFilter
import com.youssefsolh.personalwallet.presentation.entry.ENTRY_TYPES
import com.youssefsolh.personalwallet.presentation.tags.TagFilter
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.WalletDropdown
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes

/** What a list can ask its search for. */
class SearchActions(
    val onTextChanged: (String) -> Unit = {},
    val onFiltersChanged: (ListFilters) -> Unit = {},
    val onClear: () -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

/** Whether the search field and the filters are open. Survives the screen being rebuilt. */
class SearchControls internal constructor(
    val isSearchOpen: Boolean,
    /** Only when the user has just opened it, not each time the screen comes back. */
    internal val takesFocus: Boolean,
    val isFilterOpen: Boolean,
    internal val onSearchOpen: (Boolean) -> Unit,
    internal val onFilterOpen: (Boolean) -> Unit
)

@Composable
fun rememberSearchControls(state: TransactionSearchState): SearchControls {
    var isSearchOpen by rememberSaveable { mutableStateOf(state.text.isNotEmpty()) }
    var takesFocus by remember { mutableStateOf(false) }
    var isFilterOpen by rememberSaveable { mutableStateOf(false) }
    return SearchControls(
        // What was typed before Android closed the app must not be hidden
        isSearchOpen = isSearchOpen || state.text.isNotEmpty(),
        takesFocus = takesFocus,
        isFilterOpen = isFilterOpen,
        onSearchOpen = {
            isSearchOpen = it
            takesFocus = it
        },
        onFilterOpen = { isFilterOpen = it }
    )
}

/** The two buttons in the top bar of a list. */
@Composable
fun SearchAndFilterButtons(state: TransactionSearchState, controls: SearchControls, actions: SearchActions) {
    IconButton(
        onClick = {
            if (controls.isSearchOpen) actions.onTextChanged("")
            controls.onSearchOpen(!controls.isSearchOpen)
        }
    ) {
        Icon(
            painter = painterResource(if (controls.isSearchOpen) R.drawable.symbol_search_off else R.drawable.symbol_search),
            contentDescription = stringResource(if (controls.isSearchOpen) R.string.cd_close_search else R.string.action_search)
        )
    }
    val filterCount = state.filters.count
    IconButton(onClick = { controls.onFilterOpen(true) }) {
        BadgedBox(badge = { if (filterCount > 0) Badge { Text(formatCount(filterCount)) } }) {
            Icon(
                painter = painterResource(R.drawable.symbol_filter_list),
                contentDescription = if (filterCount > 0) {
                    pluralStringResource(R.plurals.wallet_filters_active, filterCount, filterCount)
                } else {
                    stringResource(R.string.action_filter)
                }
            )
        }
    }
}

/** The search field while it is open, and the filters that are set, each with a way to take it away. */
@Composable
fun SearchBar(
    state: TransactionSearchState,
    controls: SearchControls,
    actions: SearchActions,
    /** To a question, with what has been typed. Null where none can be asked. */
    onAsk: ((String) -> Unit)? = null
) {
    if (controls.isSearchOpen) {
        SearchField(state.text, actions.onTextChanged, controls.takesFocus)
        if (onAsk != null) {
            TextButton(onClick = { onAsk(state.text) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ask_title))
            }
        }
    }
    if (state.filters.count > 0) ActiveFilters(state, actions.onFiltersChanged)
}

@Composable
private fun SearchField(text: String, onTextChanged: (String) -> Unit, requestFocus: Boolean) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (requestFocus) focusRequester.requestFocus() }
    OutlinedTextField(
        value = text,
        onValueChange = onTextChanged,
        modifier = Modifier
            .inTheMiddle()
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            .focusRequester(focusRequester),
        label = { Text(stringResource(R.string.wallet_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.symbol_search), contentDescription = null) },
        trailingIcon = if (text.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onTextChanged("") }) {
                    Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
    )
}

@Composable
private fun ActiveFilters(state: TransactionSearchState, onFiltersChanged: (ListFilters) -> Unit) {
    val filters = state.filters
    Row(
        modifier = Modifier
            .inTheMiddle()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        filters.type?.let { type ->
            FilterChip(stringResource(type.labelRes())) { onFiltersChanged(filters.copy(type = null)) }
        }
        if (filters.period != TransactionPeriod.ALL) {
            FilterChip(periodLabel(filters)) { onFiltersChanged(filters.copy(period = TransactionPeriod.ALL, days = null)) }
        }
        filters.walletId?.let { id ->
            val name = state.wallets.firstOrNull { it.id == id }?.displayName() ?: stringResource(R.string.wallet_deleted_name)
            FilterChip(name) { onFiltersChanged(filters.copy(walletId = null)) }
        }
        filters.debitCardId?.let { id ->
            val name = state.debitCards.find { it.id == id }?.name ?: stringResource(R.string.debit_card_title)
            FilterChip(name) { onFiltersChanged(filters.copy(debitCardId = null)) }
        }
        filters.categoryId?.let { id ->
            val name = categoryDisplayName(id, state.categories.firstOrNull { it.id == id }?.name)
            FilterChip(if (filters.withoutSubcategories) stringResource(R.string.filter_without_subcategories, name) else name) {
                onFiltersChanged(filters.copy(categoryId = null, withoutSubcategories = false))
            }
        }
        filters.tag?.let { tag -> FilterChip(tag) { onFiltersChanged(filters.copy(tag = null)) } }
        filters.words?.let { words -> FilterChip(stringResource(R.string.ask_words, words)) { onFiltersChanged(filters.copy(words = null)) } }
        if (filters.onlyUnchecked) {
            FilterChip(stringResource(R.string.compare_open_title)) { onFiltersChanged(filters.copy(onlyUnchecked = false)) }
        }
    }
}

@Composable
private fun FilterChip(label: String, onRemove: () -> Unit) {
    val description = stringResource(R.string.cd_filter_remove, label)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = description },
        trailingIcon = { Icon(painterResource(R.drawable.symbol_close), contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) }
    )
}

@Composable
private fun periodLabel(filters: ListFilters): String = when (filters.period) {
    TransactionPeriod.ALL -> stringResource(R.string.period_all)
    TransactionPeriod.THIS_MONTH -> stringResource(R.string.period_this_month)
    TransactionPeriod.LAST_MONTH -> stringResource(R.string.period_last_month)
    TransactionPeriod.LAST_30_DAYS -> stringResource(R.string.period_last_30_days, 30)
    TransactionPeriod.THIS_YEAR -> stringResource(R.string.period_this_year)
    TransactionPeriod.CUSTOM -> filters.days?.let { formatPeriod(LocalContext.current, it.start, it.end) }
        ?: stringResource(R.string.reports_period_custom)
}

/** How many transactions were found, and what they add up to. Read out when it changes. */
@Composable
fun FoundSums(sums: TransactionSums, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = pluralStringResource(R.plurals.transactions_found, sums.count, sums.count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                R.string.found_money_in to sums.moneyIn,
                R.string.found_money_out to sums.moneyOut,
                R.string.found_money_moved to sums.moved
            ).filter { (_, amount) -> amount.signum() != 0 }.forEach { (label, amount) ->
                Text(stringResource(label, formatMoney(amount, sums.unit)), style = MaterialTheme.typography.titleMedium)
            }
        }
        WithoutRateNote(sums.withoutRate)
    }
}

/** The filters in a sheet from below. Every choice shows its effect on the list at once. */
@Composable
fun FilterSheet(
    state: TransactionSearchState,
    controls: SearchControls,
    actions: SearchActions,
    /** Not in the list of one wallet. */
    offersWallets: Boolean
) {
    if (!controls.isFilterOpen) return
    WholeBottomSheet(onDismiss = { controls.onFilterOpen(false) }) {
        FilterSheetContent(state, actions.onFiltersChanged, onDone = { controls.onFilterOpen(false) }, offersWallets)
    }
}

private enum class FilterDialog { DAYS, CATEGORY }

@Composable
fun FilterSheetContent(
    state: TransactionSearchState,
    onFiltersChanged: (ListFilters) -> Unit,
    onDone: () -> Unit,
    offersWallets: Boolean
) {
    val filters = state.filters
    var dialog by rememberSaveable { mutableStateOf<FilterDialog?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.wallet_filter_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        SectionHeading(stringResource(R.string.wallet_filter_type))
        Choices {
            ChoiceChip(
                selected = filters.type == null,
                onClick = { onFiltersChanged(filters.copy(type = null)) },
                label = stringResource(R.string.filter_all)
            )
            // In the order of the form
            ENTRY_TYPES.forEach { type ->
                ChoiceChip(
                    selected = filters.type == type,
                    onClick = { onFiltersChanged(filters.withType(type, state.categories)) },
                    label = stringResource(type.labelRes())
                )
            }
        }
        SectionHeading(stringResource(R.string.wallet_filter_period))
        Choices {
            TransactionPeriod.entries.forEach { period ->
                val isCustom = period == TransactionPeriod.CUSTOM
                ChoiceChip(
                    selected = filters.period == period,
                    onClick = {
                        // Days of one's own need to be picked first
                        if (isCustom) dialog = FilterDialog.DAYS else onFiltersChanged(filters.copy(period = period, days = null))
                    },
                    label = periodLabel(if (filters.period == period) filters else ListFilters(period = period)),
                    icon = R.drawable.symbol_date_range.takeIf { isCustom }
                )
            }
        }
        if (offersWallets) {
            WalletDropdown(
                label = stringResource(R.string.wallet_title_fallback),
                selected = state.wallets.firstOrNull { it.id == filters.walletId },
                wallets = state.wallets.forTransfers(),
                onSelected = { onFiltersChanged(filters.withWallet(it.id, state.debitCards)) },
                modifier = Modifier.fillMaxWidth(),
                noneLabel = stringResource(R.string.filter_all_wallets),
                onNoneSelected = { onFiltersChanged(filters.copy(walletId = null)) }
            )
        } else {
            UncheckedFilter(filters.onlyUnchecked) { onFiltersChanged(filters.copy(onlyUnchecked = it)) }
        }
        DebitCardFilter(state) { onFiltersChanged(filters.copy(debitCardId = it)) }
        val chosen = filters.categoryId
        // Transfers have none to choose from
        if (filters.type != TransactionType.TRANSFER) {
            PickerField(
                label = stringResource(R.string.wallet_filter_category),
                value = chosen?.let { id -> categoryDisplayName(id, state.categories.firstOrNull { it.id == id }?.name) },
                placeholder = stringResource(R.string.filter_all_categories),
                onClick = { dialog = FilterDialog.CATEGORY }
            )
        }
        if (chosen != null) {
            TextButton(onClick = { onFiltersChanged(filters.copy(categoryId = null, withoutSubcategories = false)) }) {
                Text(stringResource(R.string.filter_all_categories))
            }
        }
        TagFilter(state.tags, filters.tag, onSelected = { onFiltersChanged(filters.copy(tag = it)) })
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = { onFiltersChanged(ListFilters()) }, enabled = filters.count > 0) {
                Text(stringResource(R.string.action_clear))
            }
            Button(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_done)) }
        }
    }

    when (dialog) {
        FilterDialog.DAYS -> DateRangeDialog(
            initialStart = filters.days?.start,
            initialEnd = filters.days?.end,
            onConfirm = { start, end ->
                dialog = null
                onFiltersChanged(filters.copy(period = TransactionPeriod.CUSTOM, days = PickerDates.range(start, end)))
            },
            onDismiss = { dialog = null }
        )

        FilterDialog.CATEGORY -> CategoryDialog(
            categories = state.categoriesToChoose,
            selectedId = filters.categoryId,
            onSelected = {
                dialog = null
                onFiltersChanged(filters.copy(categoryId = it.id, withoutSubcategories = false))
            },
            onDismiss = { dialog = null }
        )

        null -> Unit
    }
}

/** Narrows a list to what was paid with one debit card. It is not there for people who have none. */
@Composable
private fun DebitCardFilter(state: TransactionSearchState, onSelected: (String?) -> Unit) {
    val cards = state.debitCardsToChoose
    if (cards.isEmpty()) return
    val selected = state.filters.debitCardId
    SectionHeading(stringResource(R.string.debit_card_title))
    Choices {
        ChoiceChip(selected = selected == null, onClick = { onSelected(null) }, label = stringResource(R.string.filter_all))
        cards.forEach { card ->
            // One card that pays from two accounts is there twice
            val account = state.wallets.find { it.id == card.walletId }?.name?.takeIf { cards.count { it.name == card.name } > 1 }
            ChoiceChip(
                selected = card.id == selected,
                onClick = { onSelected(card.id) },
                label = if (account == null) card.name else walletAndCard(account, card.name)
            )
        }
    }
}

/** A type goes together only with categories of its own: another one takes the category away. */
private fun ListFilters.withType(type: TransactionType, categories: List<Category>): ListFilters {
    val fits = categories.firstOrNull { it.id == categoryId }?.type == type
    return if (fits) copy(type = type) else copy(type = type, categoryId = null, withoutSubcategories = false)
}

@Composable
private fun Choices(content: @Composable () -> Unit) {
    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

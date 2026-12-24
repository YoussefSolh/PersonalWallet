package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.PhoneRegion
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.CurrencySearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A form that asks for a currency. When [form] calls what it is given, the list of all currencies
 * takes its place until one is chosen. The ones the app has already, [inApp], come first.
 */
@Composable
fun WithCurrencyPicker(
    inApp: List<Currency>,
    selectedCode: String?,
    onSelected: (CatalogCurrency) -> Unit,
    onAddOwn: (() -> Unit)? = null,
    form: @Composable (openPicker: () -> Unit) -> Unit
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    // Keeps how far the form was scrolled
    val stateHolder = rememberSaveableStateHolder()
    if (isChoosing) {
        CurrencyPicker(
            inApp = inApp,
            selectedCode = selectedCode,
            onSelected = {
                onSelected(it)
                isChoosing = false
            },
            onDismiss = { isChoosing = false },
            onAddOwn = onAddOwn?.let { addOwn ->
                {
                    isChoosing = false
                    addOwn()
                }
            }
        )
    } else {
        stateHolder.SaveableStateProvider("form") { form { isChoosing = true } }
    }
}

/** [CurrencyPickerContent] with all currencies of the world, in the language of the app. */
@Composable
fun CurrencyPicker(
    inApp: List<Currency>,
    selectedCode: String?,
    onSelected: (CatalogCurrency) -> Unit,
    onDismiss: () -> Unit,
    onAddOwn: (() -> Unit)? = null
) {
    BackHandler(onBack = onDismiss)
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    CurrencyPickerContent(
        currencies = remember(configuration) { CurrencyCatalog.all() },
        selectedCode = selectedCode,
        onSelected = onSelected,
        onNavigateBack = onDismiss,
        inApp = remember(configuration, inApp) { inApp.map { CurrencyCatalog.describe(it) } },
        nearby = remember(configuration) { PhoneRegion(context).countries().mapNotNull { CurrencyCatalog.codeForCountry(it) } },
        onAddOwn = onAddOwn
    )
}

/**
 * A screen for choosing one of all [currencies]. Most people need one of those [inApp] or [nearby],
 * which are at the top; for any other there is a search field, with the keyboard open unless it
 * would leave no room for the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyPickerContent(
    currencies: List<CatalogCurrency>,
    selectedCode: String?,
    onSelected: (CatalogCurrency) -> Unit,
    onNavigateBack: () -> Unit,
    /** The ones that are set up in the app already, as they are called there. */
    inApp: List<CatalogCurrency> = emptyList(),
    /** The codes of those that people pay with where the phone is from. */
    nearby: List<String> = emptyList(),
    /** With it there is a button for a currency that is not in the list. */
    onAddOwn: (() -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val isLow = isWindowLow()
    LaunchedEffect(Unit) { if (!isLow) focus.requestFocus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.currency_select)) },
                navigationIcon = { BackButton(onNavigateBack) },
                expandedHeight = formBarHeight()
            )
        }
    ) { padding ->
        CurrencyList(
            query = query,
            onQueryChanged = { query = it },
            currencies = currencies,
            selectedCode = selectedCode,
            onSelected = onSelected,
            inApp = inApp,
            nearby = nearby,
            onAddOwn = onAddOwn,
            searchFieldModifier = Modifier.focusRequester(focus),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        )
    }
}

/** The search field and what it finds, drawn from its values alone so it can be screenshot-tested. */
@Composable
fun CurrencyList(
    query: String,
    onQueryChanged: (String) -> Unit,
    currencies: List<CatalogCurrency>,
    selectedCode: String?,
    onSelected: (CatalogCurrency) -> Unit,
    inApp: List<CatalogCurrency>,
    nearby: List<String>,
    onAddOwn: (() -> Unit)?,
    modifier: Modifier = Modifier,
    searchFieldModifier: Modifier = Modifier
) {
    val others = remember(currencies, inApp) {
        val known = inApp.mapTo(mutableSetOf()) { it.code }
        currencies.filterNot { it.code in known }
    }
    val search = remember(inApp, others) { CurrencySearch(inApp + others) }
    LaunchedEffect(search) { withContext(Dispatchers.Default) { search.prepare() } }
    val hits = remember(search, query) { search.find(query) }

    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }
    // Whoever scrolls wants to see more of the list
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) keyboard?.hide() }

    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChanged,
            label = { Text(stringResource(R.string.currency_list_search)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) {
                null
            } else {
                {
                    IconButton(onClick = { onQueryChanged("") }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = searchFieldModifier
                .inTheMiddle()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        PageList(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            val row: LazyListScope.(List<CurrencySearch.Hit>) -> Unit = { found ->
                // Not the code alone: somebody's own currency can be called like another item
                items(found, key = { "currency_${it.currency.code}" }) { hit ->
                    CurrencyRow(hit, isSelected = hit.currency.code == selectedCode, onClick = { onSelected(hit.currency) })
                }
            }
            if (query.isBlank()) {
                val near = nearby.distinct().mapNotNull { code -> others.find { it.code == code } }
                section(R.string.currency_list_in_use, inApp, row)
                section(R.string.currency_list_nearby, near, row)
                section(R.string.currency_list_all, others - near.toSet(), row)
            } else {
                row(hits)
                if (hits.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.Default.SearchOff,
                            title = stringResource(R.string.currency_list_empty_title),
                            message = stringResource(R.string.currency_list_empty_message),
                            action = onAddOwn?.let {
                                { OutlinedButton(onClick = it) { Text(stringResource(R.string.currency_list_add_own)) } }
                            }
                        )
                    }
                }
            }
            if (onAddOwn != null && (query.isBlank() || hits.isNotEmpty())) {
                item(key = "own") {
                    TextButton(onClick = onAddOwn, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.currency_list_add_own))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.section(
    titleRes: Int,
    currencies: List<CatalogCurrency>,
    rows: LazyListScope.(List<CurrencySearch.Hit>) -> Unit
) {
    if (currencies.isEmpty()) return
    item(key = titleRes) {
        SectionHeading(
            text = stringResource(titleRes),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
        )
    }
    rows(currencies.map { CurrencySearch.Hit(it) })
}

/** The name, and below it what tells it apart from others with a similar name. */
@Composable
private fun CurrencyRow(hit: CurrencySearch.Hit, isSelected: Boolean, onClick: () -> Unit) {
    val currency = hit.currency
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = currency.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = listOfNotNull(currency.code, currency.symbol, hit.country).distinct().joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

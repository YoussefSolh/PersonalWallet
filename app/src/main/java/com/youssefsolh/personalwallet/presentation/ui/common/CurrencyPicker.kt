package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import java.text.Normalizer

/** A screen for choosing one of all [currencies], with a search field because there are more than a hundred. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyPickerContent(
    currencies: List<CatalogCurrency>,
    selectedCode: String?,
    onSelected: (CatalogCurrency) -> Unit,
    onNavigateBack: () -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    val found = remember(currencies, search) { currencies.matching(search) }
    // Opens at the chosen one, with a little of what comes before it
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currencies.indexOfFirst { it.code == selectedCode } - 2).coerceAtLeast(0)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.currency_picker_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(stringResource(R.string.currency_picker_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (found.isEmpty()) {
                Text(
                    text = stringResource(R.string.currency_picker_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(16.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().selectableGroup()) {
                items(found, key = { it.code }) { currency ->
                    CurrencyRow(currency, isSelected = currency.code == selectedCode, onClick = { onSelected(currency) })
                }
            }
        }
    }
}

@Composable
private fun CurrencyRow(currency: CatalogCurrency, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = currency.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (currency.symbol == currency.code) currency.code else "${currency.code} · ${currency.symbol}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** By a part of the name, the code or the symbol, whether or not the accents were typed. */
internal fun List<CatalogCurrency>.matching(search: String): List<CatalogCurrency> {
    val wanted = search.trim().withoutAccents()
    if (wanted.isEmpty()) return this
    return filter { currency ->
        listOf(currency.name, currency.code, currency.symbol).any { it.withoutAccents().contains(wanted, ignoreCase = true) }
    }
}

private val ACCENTS = Regex("[\\u0300-\\u036F]")

private fun String.withoutAccents(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "")

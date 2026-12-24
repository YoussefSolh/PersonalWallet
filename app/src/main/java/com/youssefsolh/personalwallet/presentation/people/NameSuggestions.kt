package com.youssefsolh.personalwallet.presentation.people

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.suggestNames

/**
 * Names that were used before and fit what is [typed]. Choosing one keeps the debts of a person
 * together, and saves typing. They come from the app's own debts: it does not read the contacts.
 */
@Composable
fun NameSuggestions(known: List<String>, typed: String, onChosen: (String) -> Unit) {
    val names = suggestNames(known, typed)
    if (names.isEmpty()) return
    val use = stringResource(R.string.people_use_name)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        names.forEach { name ->
            SuggestionChip(
                onClick = { onChosen(name) },
                label = { Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp)) },
                modifier = Modifier.semantics { onClick(label = use, action = null) }
            )
        }
    }
}

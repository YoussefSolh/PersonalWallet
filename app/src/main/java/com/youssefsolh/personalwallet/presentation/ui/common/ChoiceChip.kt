package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.youssefsolh.personalwallet.R

/**
 * One of several choices of which exactly one holds. Put them in a row that is a
 * `selectableGroup()`. The chosen one has a check mark, so that it can be told without
 * its colour, and a screen reader calls it a radio button.
 */
@Composable
fun ChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null
) {
    val shownIcon = if (selected) R.drawable.symbol_check else icon
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier.semantics { role = Role.RadioButton },
        enabled = enabled,
        leadingIcon = shownIcon?.let {
            { Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        }
    )
}

package com.youssefsolh.personalwallet.presentation.tags

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.util.tagKey
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.window.AlertDialog

/** Narrows a list to a tag. It is not there for people who have none. */
@Composable
fun TagFilter(tags: List<UsedTag>, selected: String?, onSelected: (String?) -> Unit) {
    if (tags.isEmpty() && selected == null) return
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label = stringResource(R.string.tag_filter),
        value = selected,
        placeholder = stringResource(R.string.filter_all_tags),
        onClick = { isChoosing = true }
    )
    if (isChoosing) {
        TagFilterDialog(
            tags = tags,
            selected = selected,
            onSelected = {
                isChoosing = false
                onSelected(it)
            },
            onDismiss = { isChoosing = false }
        )
    }
}

@Composable
private fun TagFilterDialog(tags: List<UsedTag>, selected: String?, onSelected: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_filter)) },
        text = {
            LazyColumn(modifier = Modifier.selectableGroup()) {
                item { Choice(stringResource(R.string.filter_all_tags), selected == null) { onSelected(null) } }
                items(tags) { tag -> Choice(tag.name, selected?.tagKey() == tag.name.tagKey()) { onSelected(tag.name) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun Choice(label: String, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

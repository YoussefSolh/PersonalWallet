package com.youssefsolh.personalwallet.presentation.tags

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.presentation.home.Fact
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection

/**
 * Opens the page of a tag. The navigation provides it, because the details of a transaction are shown on many screens.
 * Null where there is no way to it, in a preview for example.
 */
val LocalOpenTag = staticCompositionLocalOf<((tag: String) -> Unit)?> { null }

/** "#Holiday 2027", or "#Holiday 2027 +2" when there are more: a line in a list has only room for one. Null for none. */
@Composable
fun tagsInList(tags: List<String>): String? = when (tags.size) {
    0 -> null
    1 -> stringResource(R.string.tag_in_list, ownDirection(tags.first()))
    else -> stringResource(R.string.tag_in_list_with_more, ownDirection(tags.first()), formatCount(tags.size - 1))
}

/** The tags among the facts about a transaction. Each leads to everything that has it. */
@Composable
fun TagsFact(transaction: Transaction) {
    if (transaction.tags.isEmpty()) return
    val open = LocalOpenTag.current
    if (open == null) {
        Fact(stringResource(R.string.tags_title), transaction.tags.joinToString(" · "))
        return
    }
    Column {
        Text(
            text = stringResource(R.string.tags_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            transaction.tags.forEach { tag ->
                val what = stringResource(R.string.cd_tag_open)
                AssistChip(
                    onClick = { open(tag) },
                    label = { Text(tag) },
                    modifier = Modifier.semantics { onClick(label = what, action = null) }
                )
            }
        }
    }
}

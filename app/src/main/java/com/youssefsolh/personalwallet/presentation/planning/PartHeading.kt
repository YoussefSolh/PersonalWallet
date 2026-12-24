package com.youssefsolh.personalwallet.presentation.planning

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading

/** The heading of a part of Planning, with the way to all of it at the same place everywhere. */
@Composable
fun PartHeading(name: String, onShowAll: (() -> Unit)?) {
    val showAll = stringResource(R.string.cd_planning_show_all, name)
    Row(modifier = Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionHeading(text = name, modifier = Modifier.weight(1f))
        if (onShowAll != null) {
            TextButton(onClick = onShowAll, modifier = Modifier.semantics { contentDescription = showAll }) {
                Text(stringResource(R.string.planning_show_all))
            }
        }
    }
}

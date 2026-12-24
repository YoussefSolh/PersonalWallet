package com.youssefsolh.personalwallet.presentation.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** From this size of text on, a name and an amount side by side would break the name into pieces. */
private const val LARGE_TEXT = 1.5f

/** The rest of a row in a list: the [labels], with the [amount] beside them, or below them when the text is large. */
@Composable
internal fun RowScope.LabelsAndAmount(amount: @Composable () -> Unit, labels: @Composable ColumnScope.() -> Unit) {
    val isLarge = LocalDensity.current.fontScale >= LARGE_TEXT
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        labels()
        if (isLarge) amount()
    }
    if (!isLarge) amount()
}

package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.ui.common.OnEscape
import com.youssefsolh.personalwallet.presentation.ui.window.ModalBottomSheet

/** A sheet from below that opens to its full height at once, so that nothing of it is easily missed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WholeBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
) {
    SpokenAmounts()
    OnEscape(onDismiss)
    content()
}

package com.youssefsolh.personalwallet.presentation.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu

/**
 * For the top bar of the list with all transactions: whoever wants them out of the app, or misses
 * one, looks there first.
 */
@Composable
fun TransactionsMenu(onExport: (() -> Unit)?, onOpenDeleted: (() -> Unit)?) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.symbol_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            @Composable
            fun item(text: String, @DrawableRes icon: Int, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(text) },
                leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                onClick = {
                    isOpen = false
                    onClick()
                }
            )
            if (onExport != null) item(stringResource(R.string.settings_export), R.drawable.symbol_download, onExport)
            if (onOpenDeleted != null) item(stringResource(R.string.deleted_title), R.drawable.symbol_delete, onOpenDeleted)
        }
    }
}

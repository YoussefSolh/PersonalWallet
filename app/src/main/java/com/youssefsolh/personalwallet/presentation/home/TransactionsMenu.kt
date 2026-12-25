package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R

/**
 * For the top bar of the list with all transactions: whoever wants them out of the app, or misses
 * one, looks there first.
 */
@Composable
fun TransactionsMenu(onExport: (() -> Unit)?, onOpenDeleted: (() -> Unit)?) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            @Composable
            fun item(text: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(text) },
                leadingIcon = { Icon(icon, contentDescription = null) },
                onClick = {
                    isOpen = false
                    onClick()
                }
            )
            if (onExport != null) item(stringResource(R.string.settings_export), Icons.Default.FileDownload, onExport)
            if (onOpenDeleted != null) item(stringResource(R.string.deleted_title), Icons.Default.DeleteOutline, onOpenDeleted)
        }
    }
}

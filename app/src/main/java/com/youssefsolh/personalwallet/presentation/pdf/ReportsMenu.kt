package com.youssefsolh.personalwallet.presentation.pdf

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

/** What else can be done with the report on screen. */
@Composable
fun ReportsMenu(onOpenPdf: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.symbol_more_vert), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pdf_title)) },
                leadingIcon = { Icon(painterResource(R.drawable.symbol_picture_as_pdf), contentDescription = null) },
                onClick = {
                    isOpen = false
                    onOpenPdf()
                }
            )
        }
    }
}

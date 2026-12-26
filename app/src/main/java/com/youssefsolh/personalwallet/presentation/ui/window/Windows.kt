@file:OptIn(ExperimentalMaterial3Api::class)

package com.youssefsolh.personalwallet.presentation.ui.window

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties

/*
 * Every dialog, menu and sheet is a window of its own, and Android looks at each window separately when
 * something of another app lies over it. The ones here are those of Compose and Material, and in them a tap
 * that went through a window of another app does not count, as on the screens of the app.
 *
 * All windows of the app come from here. WindowsTest looks after that.
 */

/** Lets taps count in the window this is in only when nothing of another app lies over the place. */
@Composable
private fun OnlyClearTaps() {
    val window = LocalView.current.rootView
    SideEffect { window.filterTouchesWhenObscured = true }
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) = androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = {
        OnlyClearTaps()
        confirmButton()
    },
    dismissButton = dismissButton,
    title = title,
    text = text,
    properties = properties
)

@Composable
fun DatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) = androidx.compose.material3.DatePickerDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = {
        OnlyClearTaps()
        confirmButton()
    },
    modifier = modifier,
    dismissButton = dismissButton,
    content = content
)

@Composable
fun Dialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) =
    androidx.compose.ui.window.Dialog(onDismissRequest, properties) {
        OnlyClearTaps()
        content()
    }

@Composable
fun ModalBottomSheet(onDismissRequest: () -> Unit, sheetState: SheetState, content: @Composable ColumnScope.() -> Unit) =
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState) {
        OnlyClearTaps()
        content()
    }

@Composable
fun DropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        OnlyClearTaps()
        content()
    }

/** The menu of a field in a form, to be used in an ExposedDropdownMenuBox. */
@Composable
fun ExposedDropdownMenuBoxScope.FieldMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ExposedDropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        OnlyClearTaps()
        content()
    }

package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts

/** The line under a field: the error when there is one, otherwise the hint. An error is read out when it appears. */
@Composable
internal fun supportingLine(error: UiText?, hint: String?): (@Composable () -> Unit)? {
    val text = error?.asString() ?: hint ?: return null
    return { Text(text, modifier = if (error != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier) }
}

/**
 * Enter on a real keyboard goes on to the next part of the form, whether that is a field to type
 * into or not. The keyboard on the screen has a key of its own, which does something else in the
 * last field: it closes the keyboard.
 */
@Composable
internal fun Modifier.goesOnWithEnter(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (isEnter && event.type == KeyEventType.KeyDown) focus.moveFocus(FocusDirection.Next)
        isEnter
    }
}

/**
 * A one-line text field with an error or hint underneath. When [value] is changed from outside,
 * by a suggestion for example, the cursor goes to its end.
 */
@Composable
fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: UiText? = null,
    hint: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    /** With it the keyboard's action key is Done, and calls this. */
    onDone: (() -> Unit)? = null
) {
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    OutlinedTextField(
        value = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length)),
        onValueChange = {
            typed = it
            if (it.text != value) onValueChange(it.text)
        },
        label = { Text(label) },
        modifier = modifier
            .fillMaxWidth()
            .showsProblem(error)
            .then(if (onDone == null) Modifier.goesOnWithEnter() else Modifier),
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Done else imeAction),
        keyboardActions = KeyboardActions(onDone = onDone?.let { act -> { act() } }),
        placeholder = placeholder?.let { text -> { Text(text) } },
        isError = error != null,
        supportingText = supportingLine(error, hint)
    )
}

/**
 * A row that looks like a field and opens a chooser when tapped (a category, a wallet,
 * a date). [value] is null while nothing is chosen, and [placeholder] is shown instead.
 */
@Composable
fun PickerField(
    label: String,
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    enabled: Boolean = true,
    trailingIcon: ImageVector = Icons.Default.ArrowDropDown,
    leading: (@Composable () -> Unit)? = null
) {
    val errorText = error?.asString()
    Column(modifier = modifier.fillMaxWidth().showsProblem(error)) {
        OutlinedCard(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.DropdownList
                    if (errorText != null) error(errorText)
                },
            // The same frame as a text field
            shape = OutlinedTextFieldDefaults.shape,
            colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent),
            border = when {
                errorText != null -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
                enabled -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> CardDefaults.outlinedCardBorder(enabled = false)
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                leading?.invoke()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (errorText != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = value ?: placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (errorText != null) {
            Text(
                text = errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(start = 16.dp, top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/** A form's main button. While [busy] it shows a spinner and ignores taps. */
@Composable
fun SubmitButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) { TextOrSpinner(text, busy) }
}

/** Saves the form from the top bar, where the keyboard never covers it. */
@Composable
fun SaveButton(onClick: () -> Unit, busy: Boolean, modifier: Modifier = Modifier, text: String = stringResource(R.string.action_save)) {
    Button(onClick = onClick, enabled = !busy, modifier = modifier) { TextOrSpinner(text, busy) }
}

@Composable
private fun TextOrSpinner(text: String, busy: Boolean) {
    val saving = stringResource(R.string.state_saving)
    if (busy) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(20.dp)
                .semantics { contentDescription = saving },
            strokeWidth = 2.dp,
            color = LocalContentColor.current
        )
    } else {
        Text(text)
    }
}

/**
 * Chooses one of the user's wallets. Each option shows the wallet's balance. With a
 * [noneLabel], no wallet at all is a choice too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletDropdown(
    label: String,
    selected: Wallet?,
    wallets: List<Wallet>,
    onSelected: (Wallet) -> Unit,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    enabled: Boolean = true,
    noneLabel: String? = null,
    onNoneSelected: () -> Unit = {}
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // The field may be in a dialog. Its menu is another window
    SpokenAmounts()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier.showsProblem(error)
    ) {
        OutlinedTextField(
            value = selected?.name ?: noneLabel ?: stringResource(R.string.wallet_select),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = supportingLine(
                error,
                selected?.let { if (it.isGoal) walletLine(it) else stringResource(R.string.wallet_balance_value, walletLine(it)) }
            ),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SpokenAmounts()
            if (noneLabel != null) {
                DropdownMenuItem(
                    text = { Text(noneLabel) },
                    onClick = {
                        onNoneSelected()
                        expanded = false
                    }
                )
            }
            wallets.forEach { wallet ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(wallet.name)
                            Text(
                                text = walletLine(wallet),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onSelected(wallet)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** What is in a wallet, and for a savings goal that it is one. */
@Composable
private fun walletLine(wallet: Wallet): String {
    val balance = formatMoney(wallet.balance, wallet.unit)
    return if (wallet.isGoal) stringResource(R.string.goal_wallet_line, balance) else balance
}

/** A switch with a title and an explanation. The whole row is the control. */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Something allowed but worth a second look, such as a transfer of more than a wallet holds. */
@Composable
fun WarningText(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            // It appears while typing, below the field: read it out then
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

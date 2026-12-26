package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardItem
import com.youssefsolh.personalwallet.presentation.accounts.walletAndCard
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.ui.window.FieldMenu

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
 *
 * It goes on when the key is let go: a menu that has the focus by then would open at that moment.
 */
@Composable
internal fun Modifier.goesOnWithEnter(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (isEnter && event.type == KeyEventType.KeyUp) focus.moveFocus(FocusDirection.Next)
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
    /** What a screen reader says instead of [label], where several fields have the same one. */
    spokenLabel: String = label,
    imeAction: ImeAction = ImeAction.Next,
    /** With it the keyboard's action key is Done, and calls this. */
    onDone: (() -> Unit)? = null
) {
    val room = rememberLabelRoom()
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    OutlinedTextField(
        value = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length)),
        onValueChange = {
            typed = it
            if (it.text != value) onValueChange(it.text)
        },
        label = { FieldLabel(label, spokenLabel, room) },
        modifier = modifier
            .fillMaxWidth()
            .below(room)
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
 * The label is what a screen reader calls the field. The field itself must not have a description: that would be read
 * instead of what was typed.
 */
@Composable
internal fun FieldLabel(label: String, spokenLabel: String = label, room: LabelRoom? = null) {
    val density = LocalDensity.current
    Text(
        text = label,
        modifier = if (spokenLabel == label) Modifier else Modifier.semantics { contentDescription = spokenLabel },
        onTextLayout = { room?.above = with(density) { ((it.size.height - it.size.height / it.lineCount) / 2).toDp() } }
    )
}

/**
 * A label sits with its middle on the frame. The field has room for the upper half of one line; with large text a label
 * can have several, and the rest of them would touch what is above the field.
 */
@Stable
internal class LabelRoom {
    var above by mutableStateOf(0.dp)
}

@Composable
internal fun rememberLabelRoom(): LabelRoom = remember { LabelRoom() }

/** Reads the state only while measuring, so a longer label does not build the field anew. */
internal fun Modifier.below(room: LabelRoom): Modifier = layout { measurable, constraints ->
    val above = room.above.roundToPx()
    val field = measurable.measure(constraints.offset(vertical = -above))
    layout(field.width, field.height + above) { field.place(0, above) }
}

/**
 * Looks like a text field, but opens a chooser when tapped (a category, a currency, a date). [value]
 * is null while nothing is chosen, and [placeholder] is shown instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerField(
    label: String,
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    enabled: Boolean = true,
    /** What a screen reader says instead of [label], where several fields have the same one. */
    spokenLabel: String = label,
    @DrawableRes trailingIcon: Int = R.drawable.symbol_arrow_drop_down,
    leading: (@Composable () -> Unit)? = null
) {
    val shown = value ?: placeholder
    val errorText = error?.asString()
    val interactions = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    val room = rememberLabelRoom()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .below(room)
            .showsProblem(error)
            // The frame shows a tap and the focus, see below
            .clickable(interactions, indication = null, enabled = enabled, role = Role.DropdownList, onClick = onClick)
            .semantics {
                // The label is drawn on top of the frame, but has to be read first
                contentDescription = "$spokenLabel, $shown"
                if (errorText != null) error(errorText)
            }
            .padding(top = LABEL_ON_FRAME),
        // The frame is as wide as the form, not only as what is in it
        propagateMinConstraints = true
    ) {
        OutlinedTextFieldDefaults.DecorationBox(
            value = shown,
            innerTextField = {
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (value == null) colors.unfocusedPlaceholderColor else colors.textColor(enabled)
                )
            },
            enabled = enabled,
            singleLine = false,
            visualTransformation = VisualTransformation.None,
            interactionSource = interactions,
            isError = error != null,
            label = { FieldLabel(label, room = room) },
            leadingIcon = leading,
            trailingIcon = { Icon(painter = painterResource(trailingIcon), contentDescription = null) },
            supportingText = supportingLine(error, hint = null),
            colors = colors,
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled,
                    isError = error != null,
                    interactionSource = interactions,
                    modifier = Modifier
                        .clip(OutlinedTextFieldDefaults.shape)
                        .indication(interactions, ripple(enableFocusIndication = false)),
                    colors = colors
                )
            }
        )
    }
}

private fun TextFieldColors.textColor(enabled: Boolean): Color = if (enabled) unfocusedTextColor else disabledTextColor

/** Half the height of the label, which stands out of the frame. Material's text fields leave as much. */
private val LABEL_ON_FRAME = 8.dp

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
            .saysThatItSaves(busy)
    ) { TextOrSpinner(text, busy) }
}

/** Saves the form from the top bar, where the keyboard never covers it. */
@Composable
fun SaveButton(onClick: () -> Unit, busy: Boolean, modifier: Modifier = Modifier, text: String = stringResource(R.string.action_save)) {
    Button(onClick = onClick, enabled = !busy, modifier = modifier.saysThatItSaves(busy)) { TextOrSpinner(text, busy) }
}

/** A spinner is no name for a button. */
@Composable
private fun Modifier.saysThatItSaves(busy: Boolean): Modifier {
    if (!busy) return this
    val saving = stringResource(R.string.state_saving)
    return semantics { contentDescription = saving }
}

@Composable
private fun TextOrSpinner(text: String, busy: Boolean) {
    if (busy) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(20.dp)
                .clearAndSetSemantics { },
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
    onNoneSelected: () -> Unit = {},
    /** The cards that pay from these wallets. Each stands below its account. */
    selectedCard: DebitCard? = null,
    cards: List<DebitCard> = emptyList(),
    onCardSelected: (Wallet, DebitCard) -> Unit = { _, _ -> }
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val room = rememberLabelRoom()
    // The field may be in a dialog. Its menu is another window
    SpokenAmounts()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier.below(room).showsProblem(error)
    ) {
        OutlinedTextField(
            value = selected?.let { walletAndCard(it.displayName(), selectedCard?.name) } ?: noneLabel ?: stringResource(R.string.wallet_select),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            // With large text the card, which comes last, would not be there to see
            singleLine = selectedCard == null,
            maxLines = if (selectedCard == null) 1 else 3,
            label = { FieldLabel(label, room = room) },
            isError = error != null,
            supportingText = supportingLine(
                error,
                selected?.let { if (it.isGoal || it.isCard) walletLine(it) else stringResource(R.string.wallet_balance_value, walletLine(it)) }
            ),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
        )
        FieldMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
                            Text(wallet.displayName())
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
                cards.filter { it.walletId == wallet.id }.forEach { card ->
                    DebitCardItem(card, wallet, isSelected = card.id == selectedCard?.id) {
                        onCardSelected(wallet, card)
                        expanded = false
                    }
                }
            }
        }
    }
}

/** What is in a wallet, and for a savings goal or a credit card that it is one. */
@Composable
private fun walletLine(wallet: Wallet): String {
    val balance = formatMoney(wallet.balance, wallet.unit)
    return when {
        wallet.isGoal -> stringResource(R.string.goal_wallet_line, balance)
        wallet.isCard -> stringResource(R.string.card_wallet_line, balance)
        else -> balance
    }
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
            painter = painterResource(R.drawable.symbol_warning),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

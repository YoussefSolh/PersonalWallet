package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.sharing.MAX_FRIENDS
import com.youssefsolh.personalwallet.domain.sharing.MAX_SHARES
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.presentation.people.NameSuggestions
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.currencyLabel
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/** One line, as long as nobody wants to share the expense. A tap opens what there is to say about it. */
@Composable
internal fun SharingFields(state: AddTransactionUiState, actions: SharingActions, onSave: () -> Unit, modifier: Modifier = Modifier) {
    if (state.offersSharing) {
        ButtonWithIcon(R.drawable.symbol_handshake, stringResource(R.string.share_action), actions.onShare, modifier)
        return
    }
    val sharing = state.shared ?: return
    Column(modifier = modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.share_action),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        WhoPaid(sharing.isPaidByOther, actions.onPaidByOther)
        if (sharing.isPaidByOther) PaidByOther(state, sharing, actions, onSave) else PaidByMe(state, sharing, actions)
        Result(state)
        TextButton(onClick = actions.onStop) { Text(stringResource(R.string.share_stop)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhoPaid(isOther: Boolean, onSelected: (isOther: Boolean) -> Unit) = SingleChoiceSegmentedButtonRow(
    // As high as the higher one, when a text takes two lines
    Modifier.fillMaxWidth().height(IntrinsicSize.Min)
) {
    listOf(false to R.string.share_i_paid, true to R.string.share_other_paid).forEachIndexed { index, (other, text) ->
        SegmentedButton(
            selected = isOther == other,
            onClick = { onSelected(other) },
            modifier = Modifier.fillMaxHeight(),
            shape = SegmentedButtonDefaults.itemShape(index = index, count = 2)
        ) { Text(text = stringResource(text), textAlign = TextAlign.Center) }
    }
}

@Composable
private fun PaidByMe(state: AddTransactionUiState, sharing: SharingInput, actions: SharingActions) {
    if (sharing.friends.isNotEmpty()) Ways(sharing.way, actions.onWay)
    if (sharing.friends.isNotEmpty() && sharing.way == SharingWay.BY_SHARES) {
        CountRow(stringResource(R.string.share_me), sharing.myShares, 1..MAX_SHARES) { actions.onShares(null, it) }
    }
    sharing.friends.forEachIndexed { place, friend ->
        key(personKey(friend.name)) { Friend(state, sharing.way, place, friend, actions) }
    }
    if (sharing.friends.size >= MAX_FRIENDS) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FormTextField(
            value = sharing.newName,
            onValueChange = actions.onNameTyped,
            label = stringResource(R.string.share_add_person),
            modifier = Modifier.weight(1f),
            onDone = { actions.onAdd(null) }
        )
        IconButton(onClick = { actions.onAdd(null) }, enabled = sharing.newName.isNotBlank(), modifier = Modifier.padding(top = 8.dp)) {
            Icon(painterResource(R.drawable.symbol_add), contentDescription = stringResource(R.string.share_add_person))
        }
    }
    val present = sharing.friends.map { personKey(it.name) }.toSet()
    NameSuggestions(known = state.knownPeople.filter { personKey(it) !in present }, typed = sharing.newName, onChosen = { actions.onAdd(it) })
}

@Composable
private fun Ways(selected: SharingWay, onSelected: (SharingWay) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    SharingWay.entries.forEach { way ->
        FilterChip(
            selected = way == selected,
            onClick = { onSelected(way) },
            label = {
                Text(
                    stringResource(
                        when (way) {
                            SharingWay.EQUALLY -> R.string.share_equally
                            SharingWay.BY_SHARES -> R.string.share_by_shares
                            SharingWay.BY_AMOUNTS -> R.string.share_by_amounts
                        }
                    )
                )
            },
            leadingIcon = if (way == selected) {
                { Icon(painterResource(R.drawable.symbol_check), contentDescription = null, modifier = Modifier.size(18.dp)) }
            } else {
                null
            }
        )
    }
}

/** A name with what it owes, and the way to take it out. */
@Composable
private fun Friend(state: AddTransactionUiState, way: SharingWay, place: Int, friend: FriendInput, actions: SharingActions) = Column {
    val part = state.partOf(friend)
    Row(modifier = Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = friend.name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (way != SharingWay.BY_AMOUNTS && part != null) Text(formatOpenly(part, state.unit ?: MoneyUnit(symbol = "")))
        }
        IconButton(onClick = { actions.onRemove(place) }) {
            Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.split_remove, friend.name))
        }
    }
    when (way) {
        SharingWay.EQUALLY -> Unit
        SharingWay.BY_SHARES -> CountRow(label = null, count = friend.shares, range = 1..MAX_SHARES, spoken = friend.name) { actions.onShares(place, it) }
        SharingWay.BY_AMOUNTS -> AmountField(
            value = friend.amount,
            onValueChange = { actions.onAmountChanged(place, it) },
            label = stringResource(R.string.transaction_amount_label),
            unit = state.unit,
            error = friend.amountError,
            spokenLabel = stringResource(R.string.split_amount_of, friend.name)
        )
    }
}

@Composable
private fun PaidByOther(state: AddTransactionUiState, sharing: SharingInput, actions: SharingActions, onSave: () -> Unit) {
    FormTextField(value = sharing.payer, onValueChange = actions.onPayerChanged, label = stringResource(R.string.share_payer))
    NameSuggestions(known = state.knownPeople, typed = sharing.payer, onChosen = actions.onPayerChanged)
    if (state.currencies.size > 1) CurrencyChoice(state, actions)
    CountRow(stringResource(R.string.share_people), sharing.people, 2..MAX_FRIENDS + 1, onChanged = actions.onPeople)
    AmountField(
        value = state.myPartText,
        onValueChange = actions.onMyPartChanged,
        label = stringResource(R.string.share_my_part_label),
        unit = state.unit,
        onDone = onSave
    )
}

/** No wallet has paid, so none can say which currency it was. */
@Composable
private fun CurrencyChoice(state: AddTransactionUiState, actions: SharingActions) = Box {
    var open by rememberSaveable { mutableStateOf(false) }
    val chosen = state.currencies.find { it.code == state.currencyCode }
    PickerField(
        label = stringResource(R.string.wallet_currency_label),
        value = chosen?.let { currencyLabel(it) },
        placeholder = stringResource(R.string.currency_select),
        onClick = { open = true }
    )
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        state.currencies.forEach { currency ->
            DropdownMenuItem(
                text = { Text(currencyLabel(currency)) },
                onClick = {
                    open = false
                    actions.onCurrency(currency)
                }
            )
        }
    }
}

/** A number with a button on both sides. [spoken] is what it is about, where that is not written next to it. */
@Composable
private fun CountRow(label: String?, count: Int, range: IntRange, spoken: String = label.orEmpty(), onChanged: (Int) -> Unit) = Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically
) {
    Text(text = label.orEmpty(), modifier = Modifier.weight(1f).clearAndSetSemantics { })
    val number = formatCount(count)
    IconButton(onClick = { onChanged(count - 1) }, enabled = count > range.first) {
        Icon(painterResource(R.drawable.symbol_remove), contentDescription = stringResource(R.string.share_fewer, spoken))
    }
    Text(
        text = number,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(min = 32.dp).semantics {
            contentDescription = spoken
            stateDescription = number
            liveRegion = LiveRegionMode.Polite
        }
    )
    IconButton(onClick = { onChanged(count + 1) }, enabled = count < range.last) {
        Icon(painterResource(R.drawable.symbol_add), contentDescription = stringResource(R.string.share_more, spoken))
    }
}

/** The user's part, or what is wrong. Read out whenever it changes. */
@Composable
private fun Result(state: AddTransactionUiState) {
    val error = state.sharingError
    // When somebody else has paid, it stands in its own field right above
    val text = error ?: state.spentText()?.takeUnless { state.isPaidByOther } ?: return
    Row(
        modifier = Modifier.showsProblem(error).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (error != null) {
            Icon(
                painter = painterResource(R.drawable.symbol_warning),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.error
            )
        }
        Text(
            text = text.asString(),
            style = if (error == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (error == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
        )
    }
}

package com.youssefsolh.personalwallet.presentation.entry

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.accounts.DebitCardItem
import com.youssefsolh.personalwallet.presentation.accounts.accountIcon
import com.youssefsolh.personalwallet.presentation.accounts.walletAndCard
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryMark
import com.youssefsolh.personalwallet.presentation.ui.window.DropdownMenu
import com.youssefsolh.personalwallet.presentation.viewmodel.EntrySuggestion

/** The types in the order in which people need them. */
val ENTRY_TYPES = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)

/**
 * The title of the form for a new transaction: what it is going to be. A tap offers the other
 * types. This way the choice takes no room from the form, which the keyboard has made small.
 * [onOpen] is called when the menu is about to open.
 */
@Composable
fun TypeTitle(selected: TransactionType, onSelected: (TransactionType) -> Unit, onOpen: () -> Unit = {}) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.transaction_type_label)
    val value = stringResource(selected.labelRes())
    Box {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.DropdownList) {
                    onOpen()
                    open = true
                }
                .semantics {
                    contentDescription = label
                    stateDescription = value
                }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = value, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(painterResource(R.drawable.symbol_arrow_drop_down), contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ENTRY_TYPES.forEach { type ->
                DropdownMenuItem(
                    text = { Text(stringResource(type.labelRes())) },
                    leadingIcon = {
                        if (type == selected) Icon(painterResource(R.drawable.symbol_check), contentDescription = null) else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        open = false
                        onSelected(type)
                    }
                )
            }
        }
    }
}

/**
 * Which wallet and which day: both are usually right, so they only take one line. [wallets] is
 * null for a transfer, whose two wallets have fields of their own. [onOpen] is called when the
 * wallets are about to be shown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalletAndDay(
    wallet: Wallet?,
    wallets: List<Wallet>?,
    timestamp: Long,
    onWalletSelected: (Wallet, DebitCard?) -> Unit,
    onChooseDay: () -> Unit,
    modifier: Modifier = Modifier,
    /** What the money is paid with, when that is a card of the [wallet]. */
    card: DebitCard? = null,
    cards: List<DebitCard> = emptyList(),
    onOpen: () -> Unit = {}
) {
    val day = @Composable {
        ChoiceButton(
            label = stringResource(R.string.transaction_date_label),
            value = dayLabel(timestamp),
            icon = R.drawable.symbol_calendar_today,
            onClick = onChooseDay
        )
    }
    if (wallets == null) {
        Box(modifier) { day() }
    } else if (LocalDensity.current.fontScale > LARGE_TEXT) {
        FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WalletButton(wallet, wallets, card, cards, onWalletSelected, onOpen)
            day()
        }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A long name is cut short rather than pushing the day away
            WalletButton(wallet, wallets, card, cards, onWalletSelected, onOpen, Modifier.weight(1f, fill = false))
            day()
        }
    }
}

/** From here on two buttons do not fit next to each other. */
internal const val LARGE_TEXT = 1.3f

@Composable
private fun WalletButton(
    wallet: Wallet?,
    wallets: List<Wallet>,
    card: DebitCard?,
    cards: List<DebitCard>,
    onSelected: (Wallet, DebitCard?) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        ChoiceButton(
            label = stringResource(R.string.wallet_title_fallback),
            // Next to the day there is room for one name. The card is the one that was chosen, and its account follows from it
            value = card?.name ?: wallet?.name ?: stringResource(R.string.wallet_select),
            icon = (if (card != null) AccountIcon.DEBIT_CARD else wallet?.accountIcon ?: AccountIcon.OTHER).image,
            spoken = wallet?.let { walletAndCard(it.name, card?.name) },
            onClick = {
                onOpen()
                open = true
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SpokenAmounts()
            wallets.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(choice.name)
                            Text(
                                text = formatMoney(choice.balance, choice.unit),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = if (choice.id == wallet?.id && card == null) {
                        { Icon(painterResource(R.drawable.symbol_check), contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelected(choice, null)
                    }
                )
                cards.filter { it.walletId == choice.id }.forEach { its ->
                    DebitCardItem(its, choice, isSelected = its.id == card?.id) {
                        open = false
                        onSelected(choice, its)
                    }
                }
            }
        }
    }
}

/** A small button that shows what is chosen and opens the other choices. */
@Composable
private fun ChoiceButton(label: String, value: String, @DrawableRes icon: Int, spoken: String? = null, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(text = value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        trailingIcon = {
            Icon(painterResource(R.drawable.symbol_arrow_drop_down), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        modifier = Modifier.semantics {
            role = Role.DropdownList
            contentDescription = label
            stateDescription = spoken ?: value
        }
    )
}

/** "Today", "Yesterday" or the date. */
@Composable
internal fun dayLabel(timestamp: Long): String {
    val day = PickerDates.toPickerMillis(timestamp)
    val today = PickerDates.toPickerMillis(System.currentTimeMillis())
    return when (day) {
        today -> stringResource(R.string.day_today)
        today - DAY_MILLIS -> stringResource(R.string.day_yesterday)
        else -> formatDate(timestamp)
    }
}

private const val DAY_MILLIS = 24L * 60 * 60 * 1000

/**
 * A few categories to choose with one tap, and a way to the others. How many stand side by side
 * depends on the width and on the size of the text.
 */
@Composable
fun CategoryButtons(
    categories: List<Category>,
    selectedId: String?,
    onSelected: (Category) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The last button leads to the other categories
    val places: List<Category?> = categories + null
    val buttonWidth = 68.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // As few rows as possible, and the buttons spread evenly over them
        val most = ((maxWidth + GAP) / (buttonWidth + GAP)).toInt().coerceAtLeast(1)
        val rows = (places.size + most - 1) / most
        val columns = (places.size + rows - 1) / rows
        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(GAP)) {
            places.chunked(columns).forEach { row ->
                Row(
                    // As high as the highest of them, so that the marked one looks the same everywhere
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(GAP)
                ) {
                    row.forEach { category ->
                        if (category != null) {
                            CategoryButton(category, isSelected = category.id == selectedId, onClick = { onSelected(category) })
                        } else {
                            MoreButton(onMore)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val GAP = 4.dp
private val PICTURE = 32.dp

@Composable
private fun RowScope.CategoryButton(category: Category, isSelected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        contentColor = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        ButtonContent(category.displayName()) {
            Box {
                CategoryAvatar(icon = category.icon, colorHex = category.color, size = PICTURE)
                if (isSelected) {
                    // Not by colour alone. It has a ground of its own, or the lines of both icons would run together
                    Icon(
                        painter = painterResource(R.drawable.symbol_check_circle_filled),
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 6.dp, y = 4.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                            .size(18.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.MoreButton(onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent
    ) {
        ButtonContent(stringResource(R.string.entry_more_categories)) {
            Icon(painterResource(R.drawable.symbol_more_horiz), contentDescription = null, modifier = Modifier.size(PICTURE))
        }
    }
}

@Composable
private fun ButtonContent(name: String, picture: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .heightIn(min = 56.dp)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        picture()
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(hyphens = Hyphens.Auto),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Earlier entries that fill in the form with one tap. The row scrolls sideways when it does not
 * fit. An amount is shown where [showsAmount] says so: when it is one of the things filled in.
 */
@Composable
fun SuggestionChips(
    suggestions: List<EntrySuggestion>,
    showsAmount: (EntrySuggestion) -> Boolean,
    onChosen: (EntrySuggestion) -> Unit,
    modifier: Modifier = Modifier,
    chosen: PastEntry? = null,
    /** Another way to fill in the form, before them. */
    first: (@Composable () -> Unit)? = null
) {
    val fillIn = stringResource(R.string.entry_suggestion_use)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        first?.invoke()
        suggestions.forEach { suggestion ->
            val isChosen = suggestion.entry == chosen
            val name = suggestion.entry.description.ifBlank { suggestion.category?.displayName().orEmpty() }
            val amount = suggestion.wallet?.takeIf { showsAmount(suggestion) }
                ?.let { formatMoney(suggestion.entry.amount, it.unit) }
            FilterChip(
                selected = isChosen,
                onClick = { onChosen(suggestion) },
                label = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                        if (amount != null) Text(text = amount, maxLines = 1)
                    }
                },
                leadingIcon = when {
                    isChosen -> {
                        { Icon(painterResource(R.drawable.symbol_check), contentDescription = null, modifier = Modifier.size(18.dp)) }
                    }
                    suggestion.category != null -> {
                        { CategoryMark(suggestion.category.icon, 18.dp) }
                    }
                    // Its category has been deleted
                    else -> null
                },
                modifier = Modifier.semantics { onClick(label = fillIn, action = null) }
            )
        }
    }
}


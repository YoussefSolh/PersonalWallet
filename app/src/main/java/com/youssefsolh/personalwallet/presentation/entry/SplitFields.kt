package com.youssefsolh.personalwallet.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.guide.GuideTarget
import com.youssefsolh.personalwallet.presentation.guide.guideTarget
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/**
 * What an income or an expense is for: a few categories to choose from with one tap, or the parts of one that is for
 * several. [onChoose] opens the page with all categories, for one of the parts or for the whole.
 */
@Composable
internal fun CategoryFields(
    state: AddTransactionUiState,
    actions: AddTransactionActions,
    onChoose: (part: Int?) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.isSplit) {
        Parts(state, actions.split, onChoose, onSave, modifier)
        return
    }
    CategoryButtons(
        categories = remember(state.categories, state.habits, state.categoryId, state.storedCategory) { state.quickCategories },
        selectedId = state.categoryId,
        onSelected = actions.onCategorySelected,
        onMore = { onChoose(null) },
        modifier = modifier.guideTarget(GuideTarget.CATEGORY, done = state.categoryId)
    )
    if (state.offersSplit) {
        ButtonWithIcon(Icons.Default.CallSplit, stringResource(R.string.split_action), actions.split.onSplit, modifier.guideTarget(GuideTarget.SPLIT))
    } else if (state.isKeptWholeByInstalments) {
        Text(
            text = stringResource(R.string.split_not_in_instalments),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun Parts(
    state: AddTransactionUiState,
    actions: SplitActions,
    onChoose: (part: Int) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier
) = Column(modifier = modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Column {
        Text(
            text = stringResource(R.string.split_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        OpenAmount(state)
    }
    state.parts.forEachIndexed { place, part ->
        key(place) { Part(state, place, part, actions, onChoose, onSave.takeIf { place == state.parts.lastIndex }) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canHaveMoreParts) ButtonWithIcon(Icons.Default.Add, stringResource(R.string.split_add), actions.onAdd)
        TextButton(onClick = actions.onUseOneCategory) { Text(stringResource(R.string.split_stop)) }
    }
}

/** Whether the parts make up the whole yet. Read out whenever that changes. */
@Composable
private fun OpenAmount(state: AddTransactionUiState) {
    val text = state.openAmountText() ?: return
    val isDone = state.openAmount?.signum() == 0
    val color = if (state.splitError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .showsProblem(state.splitError)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isDone || state.splitError != null) {
            Icon(
                imageVector = if (isDone) Icons.Default.Check else Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = color
            )
        }
        Text(text = text.asString(), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** The category on one line, and below it how much and what for. */
@Composable
private fun Part(
    state: AddTransactionUiState,
    place: Int,
    part: PartInput,
    actions: SplitActions,
    onChoose: (part: Int) -> Unit,
    onDone: (() -> Unit)?
) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val category = state.findCategory(part.categoryId)
    val name = part.categoryId?.let { categoryDisplayName(it, category?.name) }
    // All parts have the same fields. Whoever does not see where one stands hears which part it belongs to
    val position = stringResource(R.string.split_part, formatCount(place + 1))
    val spokenPart = name ?: position
    val categoryLabel = stringResource(R.string.transaction_category_label)
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PickerField(
            label = categoryLabel,
            value = name,
            placeholder = stringResource(R.string.split_choose),
            onClick = { onChoose(place) },
            modifier = Modifier.weight(1f),
            error = part.categoryError,
            spokenLabel = if (name == null) "$categoryLabel, $position" else categoryLabel,
            leading = category?.let { { CategoryAvatar(icon = it.icon, colorHex = it.color, size = 32.dp) } }
        )
        IconButton(onClick = { actions.onRemove(place) }, modifier = Modifier.padding(top = 12.dp)) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.split_remove, spokenPart)
            )
        }
    }
    val amount = @Composable { fieldModifier: Modifier ->
        AmountField(
            value = state.amountOfPart(place),
            onValueChange = { actions.onAmountChanged(place, it) },
            label = stringResource(R.string.transaction_amount_label),
            unit = state.sourceWallet?.unit,
            modifier = fieldModifier,
            error = part.amountError,
            spokenLabel = stringResource(R.string.split_amount_of, spokenPart)
        )
    }
    val note = @Composable { fieldModifier: Modifier ->
        FormTextField(
            value = part.note,
            onValueChange = { actions.onNoteChanged(place, it) },
            label = stringResource(R.string.split_note_label),
            modifier = fieldModifier,
            spokenLabel = stringResource(R.string.split_note_of, spokenPart),
            onDone = onDone
        )
    }
    if (LocalDensity.current.fontScale > LARGE_TEXT) {
        amount(Modifier)
        note(Modifier)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            amount(Modifier.weight(1f))
            note(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ButtonWithIcon(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    TextButton(onClick = onClick, modifier = modifier) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize))
        Text(text)
    }

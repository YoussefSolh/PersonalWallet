package com.youssefsolh.personalwallet.presentation.entry

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.domain.sentence.SentenceReader
import com.youssefsolh.personalwallet.domain.sentence.SentenceWords
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.presentation.accounts.walletAndCard
import com.youssefsolh.personalwallet.presentation.help.Feature
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState

/** The words of the app right now, or null in a language in which sentences are not read. */
@Composable
fun rememberSentenceWording(): SentenceWording? {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        val language = configuration.locales[0].language
        if (!SentenceWords.isOffered(language)) return@remember null
        val order = DateFormat.getDateFormatOrder(context)
        SentenceWording(language, monthFirst = order.indexOf('M') < order.indexOf('d')) { it.displayName(context) }
    }
}

/** The way to the field for a sentence. It stands before the earlier entries. */
@Composable
fun SentenceChip(onClick: () -> Unit) = AssistChip(
    onClick = onClick,
    label = { Text(stringResource(R.string.sentence_open), maxLines = 1) },
    leadingIcon = { Icon(painterResource(R.drawable.symbol_edit_note), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
)

/**
 * The field for a sentence. The speech key of a keyboard types into it like any other, a few words
 * at a time, so nothing is read before the user says that it is complete.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SentenceField(state: AddTransactionUiState, actions: SentenceActions, wording: SentenceWording, modifier: Modifier = Modifier) {
    val sentence = state.sentence ?: return
    // What a keyboard is still working on must not be replaced under its hands, so the field keeps its text itself
    var typed by remember { mutableStateOf(TextFieldValue(sentence, TextRange(sentence.length))) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    val fillIn = { actions.onFillIn(wording) }
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = typed,
            onValueChange = { new ->
                if (Feature.RECEIPTS_ARE_READ && new.text.length > typed.text.length + 1 && ReceiptReader.isReceipt(new.text)) {
                    actions.onReceiptPasted(new.text)
                } else if (new.text.length <= SentenceReader.MAX_LENGTH || new.text.length < typed.text.length) {
                    val hasChanged = new.text != typed.text
                    typed = new
                    if (hasChanged) actions.onChanged(new.text)
                }
            },
            label = { Text(stringResource(R.string.sentence_label)) },
            placeholder = { Text(stringResource(R.string.sentence_example)) },
            supportingText = {
                Text(
                    text = state.sentenceNote?.asString() ?: stringResource(R.string.sentence_hint),
                    modifier = if (state.sentenceNote != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
                )
            },
            isError = state.sentenceNote != null,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (typed.text.isNotBlank()) fillIn() }),
            modifier = Modifier.fillMaxWidth().focusRequester(field)
        )
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = actions.onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_cancel)) }
            Button(onClick = fillIn, enabled = typed.text.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(if (state.sentenceNote == null) R.string.sentence_fill_in else R.string.sentence_fill_in_anyway))
            }
        }
    }
}

/** What the sentence has filled in, one by one, and what is still missing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilledInCard(state: AddTransactionUiState, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val filledIn = state.filledIn ?: return
    Card(modifier = modifier.fillMaxWidth()) {
        // Read out as soon as it appears, because the keyboard and the field for the sentence have gone away
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(stringResource(R.string.sentence_understood), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                filledIn.parts.sorted().forEach { part ->
                    val value = valueOf(part, state)
                    if (value.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.sentence_part, stringResource(part.nameRes), ownDirection(value)),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            filledIn.notesFor(state).forEach { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
        }
        if (filledIn.canBeUndone(state)) {
            TextButton(onClick = onUndo, modifier = Modifier.align(Alignment.End).padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_undo))
            }
        }
    }
}

@get:StringRes
private val SentencePart.nameRes: Int
    get() = when (this) {
        SentencePart.TYPE -> R.string.transaction_type_label
        SentencePart.AMOUNT -> R.string.transaction_amount_label
        SentencePart.DAY -> R.string.transaction_date_label
        SentencePart.WALLET -> R.string.wallet_title_fallback
        SentencePart.CATEGORY -> R.string.transaction_category_label
        SentencePart.DESCRIPTION -> R.string.transaction_description_label
        SentencePart.TAGS -> R.string.tags_title
    }

/** As it stands on the form now. Empty when the user has taken it out again. */
@Composable
private fun valueOf(part: SentencePart, state: AddTransactionUiState): String = when (part) {
    SentencePart.TYPE -> stringResource(state.type.labelRes())
    SentencePart.AMOUNT -> state.sourceWallet?.unit?.let { unit -> MoneyParser.parsePlainOrNull(state.amount, unit.decimals)?.let { formatOpenly(it, unit) } }.orEmpty()
    SentencePart.DAY -> dayLabel(state.timestamp)
    SentencePart.WALLET -> walletAndCard(state.sourceWallet?.name.orEmpty(), state.debitCard?.name)
    SentencePart.CATEGORY -> state.selectedCategory?.displayName().orEmpty()
    SentencePart.DESCRIPTION -> state.description
    SentencePart.TAGS -> if (state.tags.isEmpty()) "" else formatList(state.tags)
}

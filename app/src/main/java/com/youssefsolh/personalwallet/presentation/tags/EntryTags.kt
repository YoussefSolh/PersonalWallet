package com.youssefsolh.personalwallet.presentation.tags

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.repository.TagRepository
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.TagSpelling
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.forSearch
import com.youssefsolh.personalwallet.domain.util.hasTag
import com.youssefsolh.personalwallet.domain.util.hasTagSeparator
import com.youssefsolh.personalwallet.domain.util.splitIntoTags
import com.youssefsolh.personalwallet.domain.util.tagNamed
import com.youssefsolh.personalwallet.domain.util.tidyTag
import com.youssefsolh.personalwallet.domain.util.withoutTag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The tags that can be chosen in a form: all that are in use. */
@HiltViewModel
class KnownTagsViewModel @Inject constructor(tagRepository: TagRepository) : ViewModel() {
    val tags: StateFlow<List<UsedTag>> = flow { emitAll(tagRepository.observeTags()) }
        // Without them a tag can still be typed
        .catch { Log.w("KnownTagsViewModel", "Reading the tags failed", it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** The tags of a transaction in its form. [onOpen] is told when the dialog to choose them is about to open. */
@Composable
fun EntryTags(
    tags: List<String>,
    onTagsChanged: (List<String>) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    EntryTagsRow(
        tags = tags,
        onRemove = { onTagsChanged(tags - it) },
        onAdd = {
            onOpen()
            isChoosing = true
        },
        modifier = modifier
    )
    if (isChoosing) {
        // Only now: most transactions get no tag, and the form opens the sooner
        val known by hiltViewModel<KnownTagsViewModel>().tags.collectAsStateWithLifecycle()
        ChooseTagsDialog(
            tags = tags,
            known = known,
            onChosen = {
                isChoosing = false
                onTagsChanged(it)
            },
            onDismiss = { isChoosing = false }
        )
    }
}

/** One chip for each tag, and one to add more. */
@Composable
fun EntryTagsRow(tags: List<String>, onRemove: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { tag ->
            val description = stringResource(R.string.cd_tag_remove, tag)
            InputChip(
                selected = true,
                onClick = { onRemove(tag) },
                label = { Text(tag) },
                modifier = Modifier.semantics { contentDescription = description },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) }
            )
        }
        AssistChip(
            onClick = onAdd,
            label = { Text(stringResource(R.string.tag_add)) },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
            }
        )
    }
}

/** What is chosen in the dialog, and what is being typed there. */
internal data class TagChoice(val chosen: List<String>, val typed: String = "") {

    val isFull: Boolean get() = chosen.size >= Limits.TAGS

    /** What is typed, if it can still be added as a new tag. */
    fun newTag(known: List<UsedTag>): String? =
        typed.tidyTag().takeIf { it.isNotEmpty() && !isFull && !chosen.hasTag(it) && known.tagNamed(it) == null }

    /** The tags to offer: the chosen ones first, then those that go with what is typed. */
    fun offered(known: List<UsedTag>): List<String> {
        val wanted = typed.tidyTag().forSearch()
        val others = known.map { it.name }.filterNot { chosen.hasTag(it) }
        val matching = if (wanted.isEmpty()) others else others.filter { wanted in it.forSearch() }
        return chosen + matching.take(MAX_OFFERED)
    }

    /** Chooses [tag] or takes it away. What was typed has only been looking for it. */
    fun toggled(tag: String): TagChoice = when {
        chosen.hasTag(tag) -> copy(chosen = chosen.withoutTag(tag))
        isFull -> this
        else -> TagChoice(chosen + tag)
    }

    /** A comma ends a tag, and what comes after it is the next one. */
    fun typed(text: String, known: List<UsedTag>): TagChoice {
        if (!text.hasTagSeparator()) return copy(typed = text.cutTo(Limits.TAG_LENGTH))
        return copy(typed = text).withTyped(known)
    }

    /** With what is typed as tags, written as they were before. */
    fun withTyped(known: List<UsedTag>): TagChoice =
        TagChoice(TagSpelling(chosen + known.map { it.name }).of(chosen + typed.splitIntoTags()))

    private companion object {
        /** The latest ones. The others are found by typing. */
        const val MAX_OFFERED = 40
    }
}

@Composable
fun ChooseTagsDialog(tags: List<String>, known: List<UsedTag>, onChosen: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(tags) }
    var typed by rememberSaveable { mutableStateOf("") }
    val choice = TagChoice(chosen, typed)
    fun change(changed: TagChoice) {
        chosen = changed.chosen
        typed = changed.typed
    }
    AlertDialog(
        // What was chosen counts. Only "Cancel" forgets it
        onDismissRequest = { onChosen(choice.withTyped(known).chosen) },
        properties = DialogProperties(dismissOnClickOutside = chosen == tags && typed.isBlank()),
        title = { Text(stringResource(R.string.tags_choose_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { change(choice.typed(it, known)) },
                    label = { Text(stringResource(R.string.tag_type_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !choice.isFull,
                    supportingText = if (choice.isFull) {
                        { Text(stringResource(R.string.tags_full, Limits.TAGS)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        val done = choice.withTyped(known)
                        if (typed.isBlank()) onChosen(done.chosen) else change(done)
                    })
                )
                TagChips(choice, known, onChange = ::change)
            }
        },
        confirmButton = {
            TextButton(onClick = { onChosen(choice.withTyped(known).chosen) }) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun TagChips(choice: TagChoice, known: List<UsedTag>, onChange: (TagChoice) -> Unit) {
    val offered = remember(choice, known) { choice.offered(known) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choice.newTag(known)?.let { tag ->
            AssistChip(
                onClick = { onChange(choice.withTyped(known)) },
                label = { Text(stringResource(R.string.tag_add_named, tag)) },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
            )
        }
        offered.forEach { tag ->
            val isChosen = tag in choice.chosen
            FilterChip(
                selected = isChosen,
                onClick = { onChange(choice.toggled(tag)) },
                label = { Text(tag) },
                enabled = isChosen || !choice.isFull,
                leadingIcon = if (isChosen) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                }
            )
        }
    }
}

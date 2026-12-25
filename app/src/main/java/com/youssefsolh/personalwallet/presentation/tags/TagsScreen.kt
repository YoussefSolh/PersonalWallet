package com.youssefsolh.personalwallet.presentation.tags

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.TagChange
import com.youssefsolh.personalwallet.domain.model.UsedTag
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.joining
import com.youssefsolh.personalwallet.domain.util.tidyTag
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.common.ownDirection

class TagsActions(
    val onNavigateBack: () -> Unit = {},
    val onOpen: (tag: String) -> Unit = {},
    val onRename: (tag: String, newName: String) -> Unit = { _, _ -> },
    val onDelete: (tag: String) -> Unit = {},
    val onUndo: (List<TagChange>) -> Unit = {},
    val onMessageShown: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

@Composable
fun TagsScreen(onNavigateBack: () -> Unit, onOpenTag: (String) -> Unit, viewModel: TagsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TagsContent(
        state = state,
        actions = TagsActions(
            onNavigateBack = onNavigateBack,
            onOpen = onOpenTag,
            onRename = viewModel::rename,
            onDelete = viewModel::delete,
            onUndo = viewModel::undo,
            onMessageShown = viewModel::onMessageShown,
            onRetry = viewModel::retry
        )
    )
}

/** The list of all tags, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsContent(state: TagsUiState, actions: TagsActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(
        message = state.message,
        snackbarHostState = snackbarHostState,
        onConsumed = actions.onMessageShown,
        actionLabel = state.undoable?.let { stringResource(R.string.action_undo) },
        actionKey = state.undoable,
        onAction = { state.undoable?.let(actions.onUndo) }
    )
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    val view = LocalView.current
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.tags_title)) }, navigationIcon = { BackButton(actions.onNavigateBack) })
        }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null ->
                ErrorState(message = state.loadError.asString(), modifier = Modifier.padding(padding), onRetry = actions.onRetry)

            state.tags.isEmpty() -> EmptyState(
                icon = Icons.AutoMirrored.Filled.Label,
                title = stringResource(R.string.tags_empty_title),
                message = stringResource(R.string.tags_empty_message),
                modifier = Modifier.padding(padding).verticalScroll(rememberScrollState())
            )

            else -> PageList(modifier = Modifier.padding(padding), contentPadding = PaddingValues(bottom = 96.dp)) {
                items(state.tags, key = { it.name }) { tag ->
                    TagRow(
                        tag = tag,
                        onOpen = { actions.onOpen(tag.name) },
                        onRename = { renaming = tag.name },
                        onDelete = {
                            view.confirmTick()
                            actions.onDelete(tag.name)
                        }
                    )
                }
            }
        }
    }
    renaming?.let { tag ->
        RenameTagDialog(
            tag = tag,
            tags = state.tags,
            onRename = {
                renaming = null
                actions.onRename(tag, it)
            },
            onDismiss = { renaming = null }
        )
    }
}

@Composable
private fun TagRow(tag: UsedTag, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(text = tag.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = pluralStringResource(R.plurals.transactions_found, tag.uses, tag.uses),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRename) {
            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.cd_tag_rename, tag.name))
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.cd_tag_delete, tag.name))
        }
    }
}

@Composable
fun RenameTagDialog(tag: String, tags: List<UsedTag>, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(tag) }
    val tidy = name.tidyTag()
    val other = tags.joining(tag, tidy)
    val save = { if (tidy.isNotEmpty()) onRename(tidy) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = name == tag),
        title = { Text(stringResource(R.string.tag_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.cutTo(Limits.TAG_LENGTH) },
                label = { Text(stringResource(R.string.tag_name_label)) },
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                supportingText = if (other == null) null else ({ Text(stringResource(R.string.tag_will_join, ownDirection(other.name))) }),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() })
            )
        },
        confirmButton = {
            TextButton(onClick = save, enabled = tidy.isNotEmpty()) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

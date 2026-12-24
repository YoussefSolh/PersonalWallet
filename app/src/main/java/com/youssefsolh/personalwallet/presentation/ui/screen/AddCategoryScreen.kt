package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.EmojiIconLibrary
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.SubmitButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.labelRes
import com.youssefsolh.personalwallet.presentation.ui.common.parseColorOrNull
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCategoryUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCategoryViewModel

/** What the category form can ask for. */
class AddCategoryActions(
    val onNameChanged: (String) -> Unit = {},
    val onTypeChanged: (TransactionType) -> Unit = {},
    val onIconChanged: (String) -> Unit = {},
    val onColorChanged: (String) -> Unit = {},
    val onParentChanged: (Category?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onMessageShown: () -> Unit = {}
)

/** Creates a category, which can have a type and a name to start with, or edits [categoryId] when one is given. */
@Composable
fun AddCategoryScreen(
    categoryId: String? = null,
    initialType: TransactionType? = null,
    initialName: String = "",
    onCreated: (categoryId: String, type: TransactionType) -> Unit = { _, _ -> },
    onNavigateBack: () -> Unit,
    viewModel: AddCategoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(categoryId) { viewModel.start(categoryId, initialType, initialName) }
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) {
            state.createdId?.let { onCreated(it, state.type) }
            currentOnNavigateBack()
        }
    }

    val actions = remember(viewModel) {
        AddCategoryActions(
            onNameChanged = viewModel::onNameChanged,
            onTypeChanged = viewModel::onTypeChanged,
            onIconChanged = viewModel::onIconChanged,
            onColorChanged = viewModel::onColorChanged,
            onParentChanged = viewModel::onParentChanged,
            onSave = viewModel::save,
            onMessageShown = viewModel::clearMessage
        )
    }
    // Until start() has run the state does not know it is an edit; show the right title from the first frame
    val shown = if (categoryId != null && !state.isEditMode) state.copy(isEditMode = true, isLoading = true) else state
    AddCategoryContent(state = shown, actions = actions, onNavigateBack = onNavigateBack)
}

/** The category form, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCategoryContent(state: AddCategoryUiState, actions: AddCategoryActions, onNavigateBack: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, actions.onMessageShown)
    var choosingIcon by rememberSaveable { mutableStateOf(false) }
    var choosingColor by rememberSaveable { mutableStateOf(false) }
    var choosingParent by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isEditMode) R.string.category_edit_title else R.string.category_add_title))
                },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding)
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // What the category will look like in lists
                CategoryAvatar(
                    icon = state.icon,
                    colorHex = state.color,
                    size = 72.dp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                FormTextField(
                    value = state.name,
                    onValueChange = actions.onNameChanged,
                    label = stringResource(R.string.category_name_label),
                    placeholder = stringResource(R.string.category_name_hint),
                    error = state.nameError,
                    imeAction = ImeAction.Done
                )
                Column {
                    Row(
                        modifier = Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(TransactionType.EXPENSE, TransactionType.INCOME).forEach { type ->
                            ChoiceChip(
                                selected = state.type == type,
                                onClick = { actions.onTypeChanged(type) },
                                enabled = !state.isEditMode || state.type == type,
                                label = stringResource(type.labelRes())
                            )
                        }
                    }
                    if (state.isEditMode) {
                        Text(
                            text = stringResource(R.string.category_type_locked_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column {
                    val parent = state.parent
                    PickerField(
                        label = stringResource(R.string.category_parent_label),
                        value = parent?.displayName() ?: stringResource(R.string.category_parent_none),
                        placeholder = "",
                        onClick = { choosingParent = true },
                        enabled = !state.hasSubcategories,
                        leading = parent?.let { { CategoryAvatar(icon = it.icon, colorHex = it.color, size = 32.dp) } }
                    )
                    if (state.hasSubcategories) {
                        Text(
                            text = stringResource(R.string.category_parent_locked_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                        )
                    }
                }
                PickerField(
                    label = stringResource(R.string.category_icon_label),
                    value = state.icon,
                    placeholder = "",
                    onClick = { choosingIcon = true }
                )
                PickerField(
                    label = stringResource(R.string.category_color_label),
                    value = stringResource(colorName(state.color)),
                    placeholder = "",
                    onClick = { choosingColor = true },
                    leading = {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(parseColorOrNull(state.color) ?: MaterialTheme.colorScheme.primaryContainer)
                        )
                    }
                )
                SubmitButton(
                    text = stringResource(if (state.isEditMode) R.string.action_save_changes else R.string.category_submit),
                    onClick = actions.onSave,
                    busy = state.isSaving || state.isSaved
                )
            }
        }
    }

    if (choosingParent) {
        CategoryDialog(
            title = stringResource(R.string.category_parent_label),
            categories = state.possibleParents.orEmpty(),
            selectedId = state.parent?.id,
            onSelected = { parent ->
                choosingParent = false
                actions.onParentChanged(parent)
            },
            onDismiss = { choosingParent = false },
            noneLabel = stringResource(R.string.category_parent_none),
            onNoneSelected = {
                choosingParent = false
                actions.onParentChanged(null)
            }
        )
    }

    if (choosingIcon) {
        GridChooser(title = stringResource(R.string.category_icon_choose), onDismiss = { choosingIcon = false }) {
            LazyVerticalGrid(columns = GridCells.Adaptive(48.dp), modifier = Modifier.heightIn(max = 400.dp)) {
                items(ICONS) { emoji ->
                    val selected = emoji == state.icon
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .selectable(selected = selected, role = Role.RadioButton) {
                                actions.onIconChanged(emoji)
                                choosingIcon = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Sized like the box around it, so that a large font setting does not cut it off
                        Text(text = emoji, fontSize = with(LocalDensity.current) { 24.dp.toSp() })
                    }
                }
            }
        }
    }

    if (choosingColor) {
        GridChooser(title = stringResource(R.string.category_color_choose), onDismiss = { choosingColor = false }) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(48.dp),
                modifier = Modifier.heightIn(max = 400.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(CATEGORY_COLORS) { (hex, nameRes) ->
                    val selected = hex.equals(state.color, ignoreCase = true)
                    val color = parseColorOrNull(hex) ?: Color.Gray
                    val name = stringResource(nameRes)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(color)
                            .selectable(selected = selected, role = Role.RadioButton) {
                                actions.onColorChanged(hex)
                                choosingColor = false
                            }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = if (color.luminance() > 0.4f) Color.Black else Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridChooser(title: String, onDismiss: () -> Unit, grid: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Box(Modifier.fillMaxWidth()) { grid() } },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

private val ICONS = EmojiIconLibrary.availableIcons.distinct()

/** The colours to choose from, each with a name for screen readers and for telling them apart. */
private val CATEGORY_COLORS: List<Pair<String, Int>> = listOf(
    "#F44336" to R.string.color_red,
    "#E91E63" to R.string.color_pink,
    "#9C27B0" to R.string.color_purple,
    "#673AB7" to R.string.color_deep_purple,
    "#3F51B5" to R.string.color_indigo,
    "#2196F3" to R.string.color_blue,
    "#03A9F4" to R.string.color_light_blue,
    "#00BCD4" to R.string.color_cyan,
    "#009688" to R.string.color_teal,
    "#4CAF50" to R.string.color_green,
    "#8BC34A" to R.string.color_light_green,
    "#CDDC39" to R.string.color_lime,
    "#FFEB3B" to R.string.color_yellow,
    "#FFC107" to R.string.color_amber,
    "#FF9800" to R.string.color_orange,
    "#FF5722" to R.string.color_deep_orange,
    "#795548" to R.string.color_brown,
    "#9E9E9E" to R.string.color_gray,
    "#607D8B" to R.string.color_blue_gray,
    "#000000" to R.string.color_black
)

@StringRes
private fun colorName(hex: String): Int =
    CATEGORY_COLORS.firstOrNull { it.first.equals(hex, ignoreCase = true) }?.second ?: R.string.color_custom

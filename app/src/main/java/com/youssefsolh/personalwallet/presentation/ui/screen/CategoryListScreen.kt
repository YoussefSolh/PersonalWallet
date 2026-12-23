package com.youssefsolh.personalwallet.presentation.ui.screen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.viewmodel.CategoryListUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.CategoryListViewModel

@Composable
fun CategoryListScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAddCategory: () -> Unit,
    onNavigateToEditCategory: (String) -> Unit,
    viewModel: CategoryListViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CategoryListContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onAdd = onNavigateToAddCategory,
        onEdit = onNavigateToEditCategory,
        onDelete = viewModel::delete,
        onRetry = viewModel::retry,
        onMessageShown = viewModel::clearMessage
    )
}

/** The categories, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListContent(
    state: CategoryListUiState,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (categoryId: String) -> Unit,
    onDelete: (categoryId: String) -> Unit,
    onRetry: () -> Unit,
    onMessageShown: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessageEffect(state.message, snackbarHostState, onMessageShown)
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_categories)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.category_add_title)) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.isLoading -> LoadingState(Modifier.padding(padding))

            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = onRetry
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                // Room at the bottom so the last category is not hidden behind the button
                contentPadding = PaddingValues(start = 16.dp, end = 4.dp, bottom = 96.dp)
            ) {
                categorySection(R.string.categories_expense, state.expense, onEdit) { deletingId = it }
                categorySection(R.string.categories_income, state.income, onEdit) { deletingId = it }
            }
        }
    }

    (state.expense + state.income).firstOrNull { it.id == deletingId }?.let { category ->
        ConfirmDialog(
            title = stringResource(R.string.category_delete_title),
            message = stringResource(R.string.category_delete_message, category.displayName()),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletingId = null
                onDelete(category.id)
            },
            onDismiss = { deletingId = null }
        )
    }
}

/** The user's own categories come first, because those are the ones that can be changed. */
private fun LazyListScope.categorySection(
    titleRes: Int,
    categories: List<Category>,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    if (categories.isEmpty()) return
    item(key = "title_$titleRes") {
        SectionHeading(text = stringResource(titleRes), modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    }
    items(categories.sortedBy { it.isDefault }, key = { it.id }) { category ->
        CategoryRow(category = category, onEdit = { onEdit(category.id) }, onDelete = { onDelete(category.id) })
    }
}

@Composable
private fun CategoryRow(category: Category, onEdit: () -> Unit, onDelete: () -> Unit) {
    val name = category.displayName()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryAvatar(icon = category.icon, colorHex = category.color, size = 40.dp)
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        )
        if (!category.isDefault) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.cd_category_edit, name))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_category_delete, name))
            }
        }
    }
}

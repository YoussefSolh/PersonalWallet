package com.youssefsolh.personalwallet.presentation.entry

import android.content.Context
import android.icu.text.Collator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.util.CategoryArrangement
import com.youssefsolh.personalwallet.domain.util.CategoryGroup
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.guide.GuidePause
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.isWindowLow

/** The name of a category as the screens show it, for sorting and searching. */
fun Category.displayName(context: Context): String = builtInCategoryNameRes(id)?.let(context::getString) ?: name

/** [categories] in the order for the reader of this screen. */
@Composable
fun rememberArrangement(
    categories: List<Category>,
    use: Map<String, Double> = emptyMap(),
    selectedId: String? = null
): CategoryArrangement {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(categories, use, selectedId, configuration) {
        val names = categories.associate { it.id to it.displayName(context) }
        val collator = Collator.getInstance(configuration.locales[0])
        CategoryArrangement(categories, { names[it.id].orEmpty() }, { a, b -> collator.compare(a, b) }, use, selectedId)
    }
}

/**
 * Every category on a page of its own, over the form it is for. Without [onAddCategory] no new one
 * can be made here. With a [noneLabel], no category at all is a choice too.
 *
 * Where there is little height the search field takes the place of the title: with the keyboard
 * open there would be no room left for what it finds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPage(
    categories: List<Category>,
    selectedId: String?,
    use: Map<String, Double>,
    onSelected: (Category) -> Unit,
    onAddCategory: ((name: String) -> Unit)?,
    onClose: () -> Unit,
    title: String = stringResource(R.string.transaction_category_dialog_title),
    noneLabel: String? = null,
    onNoneSelected: () -> Unit = {}
) {
    BackHandler(onBack = onClose)
    GuidePause()
    var query by rememberSaveable { mutableStateOf("") }
    val isLow = isWindowLow()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { if (isLow) SearchField(query, onQueryChanged = { query = it }, hasLabel = false) else Text(title) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    if (onAddCategory != null) {
                        IconButton(onClick = { onAddCategory("") }) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.transaction_category_add))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .inTheMiddle()
                .padding(horizontal = 16.dp)
        ) {
            if (!isLow) SearchField(query, onQueryChanged = { query = it })
            Choices(categories, selectedId, query, use, onSelected, onAddCategory, noneLabel, onNoneSelected)
        }
    }
}

/**
 * A search field and the categories with their subcategories: the most used ones, then the others
 * by name, and behind a button the built-in ones that few people need.
 */
@Composable
fun CategoryChooser(
    categories: List<Category>,
    selectedId: String?,
    onSelected: (Category) -> Unit,
    modifier: Modifier = Modifier,
    use: Map<String, Double> = emptyMap(),
    /** Goes on to make a new category, with what was searched for as its name. */
    onAddCategory: ((name: String) -> Unit)? = null,
    /** With it, no category at all is a choice too. */
    noneLabel: String? = null,
    onNoneSelected: () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(modifier = modifier) {
        SearchField(query, onQueryChanged = { query = it })
        Choices(categories, selectedId, query, use, onSelected, onAddCategory, noneLabel, onNoneSelected)
    }
}

@Composable
private fun SearchField(query: String, onQueryChanged: (String) -> Unit, hasLabel: Boolean = true) {
    val hint: @Composable () -> Unit = { Text(stringResource(R.string.category_search)) }
    OutlinedTextField(
        value = query,
        // No category has a longer name
        onValueChange = { onQueryChanged(it.cutTo(Limits.NAME_LENGTH)) },
        label = hint.takeIf { hasLabel },
        placeholder = hint.takeUnless { hasLabel },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onQueryChanged("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun Choices(
    categories: List<Category>,
    selectedId: String?,
    query: String,
    use: Map<String, Double>,
    onSelected: (Category) -> Unit,
    onAddCategory: ((name: String) -> Unit)?,
    noneLabel: String?,
    onNoneSelected: () -> Unit
) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val arrangement = rememberArrangement(categories, use, selectedId)
    val found = remember(arrangement, query) { if (query.isBlank()) null else arrangement.find(query) }
    LazyColumn(modifier = Modifier.selectableGroup(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        if (noneLabel != null && query.isBlank()) {
            item(key = "none") {
                ChoiceRow(name = noneLabel, isSelected = selectedId == null, onClick = onNoneSelected)
            }
        }
        when {
            found != null && found.isEmpty() -> item(key = "nothing_found") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 16.dp)) {
                    Text(stringResource(R.string.category_search_nothing))
                    if (onAddCategory != null) {
                        TextButton(onClick = { onAddCategory(query.trim()) }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                            Text(stringResource(R.string.transaction_category_add))
                        }
                    }
                }
            }

            found != null -> groups(found, selectedId, onSelected)

            categories.isEmpty() -> item(key = "none_yet") {
                Text(stringResource(R.string.transaction_category_none), modifier = Modifier.padding(vertical = 16.dp))
            }

            else -> {
                if (arrangement.mostUsed.isNotEmpty()) {
                    heading(R.string.category_most_used)
                    groups(arrangement.mostUsed, selectedId, onSelected)
                    if (arrangement.others.isNotEmpty()) heading(R.string.category_others)
                }
                groups(arrangement.others, selectedId, onSelected)
                if (arrangement.rare.isNotEmpty()) {
                    if (showsAll) {
                        heading(R.string.category_all)
                        groups(arrangement.rare, selectedId, onSelected)
                    } else {
                        item(key = "all") {
                            TextButton(onClick = { showsAll = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                Text(stringResource(R.string.category_all))
                                Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.heading(titleRes: Int) = item(key = "heading_$titleRes") {
    SectionHeading(text = stringResource(titleRes), modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

private fun LazyListScope.groups(groups: List<CategoryGroup>, selectedId: String?, onSelected: (Category) -> Unit) {
    groups.forEach { group ->
        item(key = group.main.id) {
            ChoiceRow(
                name = group.main.displayName(),
                category = group.main,
                isSelected = group.main.id == selectedId,
                onClick = { onSelected(group.main) }
            )
        }
        group.children.forEach { child ->
            item(key = child.id) {
                ChoiceRow(
                    name = child.displayName(),
                    category = child,
                    isSelected = child.id == selectedId,
                    onClick = { onSelected(child) },
                    parentName = group.main.displayName()
                )
            }
        }
    }
}

/** One category to choose. A subcategory, which has a [parentName], stands further in. */
@Composable
private fun ChoiceRow(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    category: Category? = null,
    parentName: String? = null
) {
    // Standing further in says nothing to someone who can't see it
    val spokenName = parentName?.let { stringResource(R.string.cd_category_below, name, it) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(start = if (parentName != null) 24.dp else 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (category != null) {
            CategoryAvatar(icon = category.icon, colorHex = category.color, size = if (parentName != null) 32.dp else 40.dp)
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .semantics { if (spokenName != null) contentDescription = spokenName }
        )
        if (isSelected) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

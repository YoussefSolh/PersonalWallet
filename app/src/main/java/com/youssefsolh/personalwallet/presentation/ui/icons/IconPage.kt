package com.youssefsolh.personalwallet.presentation.ui.icons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.presentation.ui.common.FormTextField
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import com.youssefsolh.personalwallet.presentation.ui.common.isWindowLow

/** The icon as it will show in lists. A tap opens the choice. */
@Composable
fun ChooseIconButton(icon: String, colorHex: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CategoryAvatar(icon = icon, colorHex = colorHex, size = 72.dp)
        Text(
            text = stringResource(R.string.category_icon_choose),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * All icons on a page of its own, over the form it is for: in groups, with a search, and at the end
 * a field for an emoji that is not among them. [onChosen] gets the emoji to save.
 *
 * Where there is little height the search field takes the place of the title, as on the page with
 * the categories.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconPage(selected: String, onChosen: (String) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var query by rememberSaveable { mutableStateOf("") }
    val isLow = isWindowLow()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (isLow) SearchField(query, onQueryChanged = { query = it }, hasLabel = false)
                    else Text(stringResource(R.string.category_icon_choose))
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.action_close))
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
            Icons(query, selected, onChosen)
        }
    }
}

@Composable
private fun Icons(query: String, selected: String, onChosen: (String) -> Unit) {
    val context = LocalContext.current
    val found = remember(query, LocalConfiguration.current) { IconSearch.find(query, context::getString) }
    val current = CategoryIcon.of(selected)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(52.dp),
        modifier = Modifier.selectableGroup(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        found.forEach { (group, icons) ->
            item(key = group, span = { GridItemSpan(maxLineSpan) }) {
                SectionHeading(text = stringResource(group.nameRes), modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            }
            items(icons, key = { it }) { icon ->
                IconChoice(icon, isSelected = icon == current, onClick = { onChosen(icon.emoji) })
            }
        }
        item(key = "own", span = { GridItemSpan(maxLineSpan) }) {
            Column(modifier = Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (found.isEmpty()) Text(stringResource(R.string.icon_search_nothing))
                FormTextField(
                    value = if (current == null) selected else "",
                    onValueChange = { text -> IconSearch.emojiIn(text)?.let(onChosen) },
                    label = stringResource(R.string.icon_own_emoji),
                    imeAction = ImeAction.Done,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun IconChoice(icon: CategoryIcon, isSelected: Boolean, onClick: () -> Unit) {
    val name = stringResource(icon.nameRes)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(PictureShape)
                .background(if (isSelected) colors.primary else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(LocalContentColor provides if (isSelected) colors.onPrimary else colors.onSurface) {
                CategoryMark(icon.emoji, 28.dp)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChanged: (String) -> Unit, hasLabel: Boolean = true) {
    val hint: @Composable () -> Unit = { Text(stringResource(R.string.icon_search)) }
    OutlinedTextField(
        value = query,
        onValueChange = { onQueryChanged(it.cutTo(Limits.NAME_LENGTH)) },
        label = hint.takeIf { hasLabel },
        placeholder = hint.takeUnless { hasLabel },
        leadingIcon = { Icon(painterResource(R.drawable.symbol_search), contentDescription = null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { onQueryChanged("") }) {
                    Icon(painterResource(R.drawable.symbol_close), contentDescription = stringResource(R.string.cd_clear_search))
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth()
    )
}

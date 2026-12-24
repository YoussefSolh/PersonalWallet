package com.youssefsolh.personalwallet.presentation.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.importing.CategoryChoice
import com.youssefsolh.personalwallet.domain.importing.CategoryPlan
import com.youssefsolh.personalwallet.domain.importing.CategoryUse
import com.youssefsolh.personalwallet.domain.importing.FileEntry
import com.youssefsolh.personalwallet.domain.importing.ImportPlan
import com.youssefsolh.personalwallet.domain.importing.WalletChoice
import com.youssefsolh.personalwallet.domain.importing.WalletPlan
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod

/** Everything the import would do, before it does it. */
@Composable
internal fun PreviewStep(
    state: PreviewUiState,
    fileName: String,
    currencies: List<Currency>,
    actions: ImportActions,
    modifier: Modifier = Modifier
) {
    val plan = state.plan
    var openWallet by rememberSaveable { mutableStateOf<Int?>(null) }

    PageList(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SummaryCard(plan, source = state.app?.name() ?: fileName) }
        item { SectionHeading(stringResource(R.string.import_wallets_title), Modifier.padding(top = 8.dp)) }
        itemsIndexed(plan.wallets) { index, wallet -> WalletCard(wallet, currencies, onClick = { openWallet = index }) }
        if (plan.categories.isNotEmpty()) item { CategoriesCard(plan, actions.onShowCategories) }
        if (plan.newCurrencies.isNotEmpty()) item { CurrenciesCard(plan.newCurrencies) }
        if (plan.duplicates.isNotEmpty()) {
            item {
                AsideCard(
                    title = pluralStringResource(R.plurals.import_known_title, plan.duplicates.size, formatCount(plan.duplicates.size)),
                    message = stringResource(R.string.import_known_message),
                    isAdded = state.withDuplicates,
                    onAddedChange = actions.onChooseDuplicates,
                    count = plan.duplicates.size
                ) { shown -> plan.duplicates.take(shown).forEach { EntryRow(it, currencies) } }
            }
        }
        if (plan.future.isNotEmpty()) {
            item {
                AsideCard(
                    title = pluralStringResource(R.plurals.import_future_title, plan.future.size, formatCount(plan.future.size)),
                    message = stringResource(R.string.import_future_message),
                    isAdded = state.withFuture,
                    onAddedChange = actions.onChooseFuture,
                    count = plan.future.size
                ) { shown -> plan.future.take(shown).forEach { EntryRow(it, currencies) } }
            }
        }
        if (state.unreadableCount > 0) {
            item {
                AsideCard(
                    title = pluralStringResource(R.plurals.import_unreadable_title, state.unreadableCount, formatCount(state.unreadableCount)),
                    count = state.unreadableCount
                ) { shown -> state.unreadable.take(shown).forEach { ProblemRow(it) } }
            }
        }
        item { NewestCard(plan.entries, currencies) }
        item { TextButton(onClick = actions.onChangeColumns) { Text(stringResource(R.string.import_change_reading)) } }
    }

    openWallet?.let { index ->
        plan.wallets.getOrNull(index)?.let { wallet ->
            WalletDialog(
                plan = wallet,
                currencies = currencies,
                onTry = { actions.onTryWallet(wallet.file, it) },
                onChosen = { choice ->
                    openWallet = null
                    actions.onChooseWallet(wallet.file, choice)
                },
                onDismiss = { openWallet = null }
            )
        }
    }
}

@Composable
private fun SummaryCard(plan: ImportPlan, source: String) {
    ImportCard(title = null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(transactionCount(plan.entries.size), style = MaterialTheme.typography.headlineSmall)
            val first = plan.firstTime
            val last = plan.lastTime
            if (first != null && last != null) Text(formatPeriod(LocalContext.current, first, last), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.import_from_app, source),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column {
            listOf(
                R.string.import_count_income to plan.incomeCount,
                R.string.import_count_expenses to plan.expenseCount,
                R.string.import_count_transfers to plan.transferCount,
                R.string.import_count_balances to plan.balanceCount,
                R.string.import_left_out to plan.leftOutCount
            ).filter { it.second > 0 }.forEach { (label, count) ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) {}) {
                    Text(stringResource(label), modifier = Modifier.weight(1f))
                    Text(formatCount(count))
                }
            }
        }
    }
}

/** A wallet of the file and what becomes of it. A tap changes that. */
@Composable
private fun WalletCard(plan: WalletPlan, currencies: List<Currency>, onClick: () -> Unit) {
    val choice = plan.choice
    val balance = plan.balance?.let { formatMoney(it, plan.wallet?.unit ?: currencies.unitOf(plan.file.currency)) }
    val target = when (choice) {
        null -> stringResource(R.string.import_wallet_choose)
        is WalletChoice.Create -> stringResource(R.string.import_wallet_new, choice.name)
        is WalletChoice.Existing -> stringResource(R.string.import_wallet_existing, plan.wallet?.name.orEmpty())
        WalletChoice.LeaveOut -> stringResource(R.string.import_left_out)
    }
    ChoiceCard(
        title = plan.file.name.ifEmpty { stringResource(R.string.import_wallet_unnamed) },
        count = plan.count,
        target = target,
        detail = when {
            balance == null -> null
            plan.keepsBalance -> stringResource(R.string.import_balance_stays, balance)
            plan.isNew -> stringResource(R.string.wallet_balance_value, balance)
            else -> stringResource(R.string.import_balance_becomes, balance)
        },
        isOpen = !plan.isDecided,
        onClick = onClick
    )
}

/** Something in the file and what becomes of it. With [isOpen] the user still has to decide. */
@Composable
private fun ChoiceCard(
    title: String,
    count: Int,
    target: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    isOpen: Boolean = false,
    leading: (@Composable () -> Unit)? = null
) {
    OutlinedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { role = Role.DropdownList },
        colors = if (isOpen) {
            CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        } else {
            CardDefaults.outlinedCardColors()
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            leading?.invoke()
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = target, style = MaterialTheme.typography.bodyLarge)
                detail?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                if (count > 0) {
                    Text(
                        text = transactionCount(count),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOpen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
}

@Composable
private fun CategoriesCard(plan: ImportPlan, onClick: () -> Unit) {
    ImportCard(stringResource(R.string.settings_categories)) {
        val new = plan.categories.count { it.isNew }
        Text(stringResource(R.string.import_categories_summary, formatCount(plan.categories.size - new), formatCount(new)))
        TextButton(onClick = onClick) { Text(stringResource(R.string.import_categories_show)) }
    }
}

@Composable
private fun CurrenciesCard(new: List<Currency>) {
    ImportCard(stringResource(R.string.import_currencies_title)) {
        Text(stringResource(R.string.import_currencies_message, formatList(new.map { it.code })))
    }
}

/** Rows that are not among the transactions to be added, with a switch for those that could be. */
@Composable
private fun AsideCard(
    title: String,
    count: Int,
    message: String? = null,
    isAdded: Boolean = false,
    onAddedChange: ((Boolean) -> Unit)? = null,
    rows: @Composable (shown: Int) -> Unit
) {
    var isShown by rememberSaveable { mutableStateOf(false) }
    ImportCard(title) {
        if (onAddedChange != null) {
            SwitchRow(
                title = stringResource(R.string.import_add_anyway),
                subtitle = message.orEmpty(),
                checked = isAdded,
                onCheckedChange = onAddedChange
            )
        }
        TextButton(onClick = { isShown = !isShown }) {
            Text(stringResource(if (isShown) R.string.import_hide_rows else R.string.import_show_rows))
        }
        if (isShown) {
            rows(SHOWN_ROWS)
            if (count > SHOWN_ROWS) {
                Text(
                    text = stringResource(R.string.import_more_rows, formatCount(count - SHOWN_ROWS)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private const val SHOWN_ROWS = 20

/** A few transactions as they will be, for a last look at whether they are read rightly. */
@Composable
private fun NewestCard(entries: List<FileEntry>, currencies: List<Currency>) {
    if (entries.isEmpty()) return
    ImportCard(stringResource(R.string.import_newest_title)) {
        entries.asSequence().sortedByDescending { it.time }.take(NEWEST).forEach { EntryRow(it, currencies) }
    }
}

private const val NEWEST = 5

/** Where each category of the file goes. */
@Composable
internal fun CategoriesStep(state: PreviewUiState, actions: ImportActions, modifier: Modifier = Modifier) {
    val plans = state.plan.categories
    var openCategory by rememberSaveable { mutableStateOf<String?>(null) }

    PageList(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.import_categories_message), style = MaterialTheme.typography.bodyLarge) }
        for (isIncome in listOf(false, true)) {
            val part = plans.filter { it.use.isIncome == isIncome }
            if (part.isEmpty()) continue
            item {
                SectionHeading(
                    stringResource(if (isIncome) R.string.import_count_income else R.string.import_count_expenses),
                    Modifier.padding(top = 8.dp)
                )
            }
            itemsIndexed(part, key = { _, plan -> plan.use.key() }) { _, plan ->
                CategoryCard(plan, onClick = { openCategory = plan.use.key() })
            }
        }
    }

    plans.firstOrNull { it.use.key() == openCategory }?.let { plan ->
        CategoryChoiceDialog(
            plan = plan,
            categories = state.categories.filter { it.type == if (plan.use.isIncome) TransactionType.INCOME else TransactionType.EXPENSE },
            onChosen = { choice ->
                openCategory = null
                actions.onChooseCategory(plan.use, choice)
            },
            onDismiss = { openCategory = null }
        )
    }
}

private fun CategoryUse.key(): String = listOf(isIncome, category?.parent, category?.name).joinToString("\u0000")

@Composable
private fun CategoryCard(plan: CategoryPlan, onClick: () -> Unit) {
    val parent = plan.use.category?.parent
    ChoiceCard(
        title = plan.use.category?.name ?: stringResource(R.string.category_unknown),
        count = plan.count,
        target = when (plan.choice) {
            CategoryChoice.Create ->
                if (parent == null) stringResource(R.string.import_category_new) else stringResource(R.string.import_category_new_in, parent)
            is CategoryChoice.Existing -> stringResource(
                R.string.import_category_goes,
                plan.category?.displayName() ?: stringResource(R.string.category_unknown)
            )
            CategoryChoice.LeaveOut -> stringResource(R.string.import_left_out)
        },
        onClick = onClick,
        // Those below another one are set in
        modifier = if (parent == null) Modifier else Modifier.padding(start = 24.dp),
        leading = plan.category?.let { category -> { CategoryAvatar(icon = category.icon, colorHex = category.color, size = 40.dp) } }
    )
}

@Composable
private fun CategoryChoiceDialog(
    plan: CategoryPlan,
    categories: List<Category>,
    onChosen: (CategoryChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val name = plan.use.category?.name
    val byId = categories.associateBy { it.id }
    val create = if (name == null) null else Option<CategoryChoice>(CategoryChoice.Create, stringResource(R.string.import_category_create))
    OptionDialog(
        title = name ?: stringResource(R.string.category_unknown),
        options = listOfNotNull(create) +
            Option(CategoryChoice.LeaveOut, stringResource(R.string.import_leave_out_transactions)) +
            categories.map { category ->
                Option(
                    value = CategoryChoice.Existing(category.id),
                    label = category.displayName(),
                    detail = category.parentId?.let { byId[it] }?.displayName(),
                    leading = { CategoryAvatar(icon = category.icon, colorHex = category.color, size = 32.dp) }
                )
            },
        selected = plan.choice,
        onSelected = onChosen,
        onDismiss = onDismiss
    )
}

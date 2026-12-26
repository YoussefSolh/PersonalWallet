package com.youssefsolh.personalwallet.presentation.matching

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.matching.BankLine
import com.youssefsolh.personalwallet.domain.matching.Doubt
import com.youssefsolh.personalwallet.domain.matching.GroupAnswer
import com.youssefsolh.personalwallet.domain.matching.LineTarget
import com.youssefsolh.personalwallet.domain.matching.MissingLine
import com.youssefsolh.personalwallet.domain.matching.OpenPayment
import com.youssefsolh.personalwallet.domain.matching.OwnUnit
import com.youssefsolh.personalwallet.domain.matching.Statement
import com.youssefsolh.personalwallet.domain.matching.UnclearGroup
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.withMarksForIsolates
import com.youssefsolh.personalwallet.presentation.home.OpenTransaction
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.home.amountText
import com.youssefsolh.personalwallet.presentation.home.isTextLarge
import com.youssefsolh.personalwallet.presentation.importing.ImportCard
import com.youssefsolh.personalwallet.presentation.importing.Option
import com.youssefsolh.personalwallet.presentation.importing.OptionDialog
import com.youssefsolh.personalwallet.presentation.importing.ProblemRow
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.QuietButton
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.categoryDisplayName
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.common.formatCount
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatPeriod
import com.youssefsolh.personalwallet.presentation.ui.common.formatSignedMoney
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.ui.theme.moneyColors

private const val MOST_ROWS_IN_CARD = 20

/** What the statement and the wallet have in common, what is missing on either side, and the balance at the end. */
@Composable
internal fun ResultStep(result: MatchResult, fileName: String, actions: MatchActions, open: OpenTransaction, modifier: Modifier = Modifier) {
    val statement = result.statement
    val settled = result.settled
    var showsFound by rememberSaveable { mutableStateOf(false) }
    var changedLine by rememberSaveable { mutableStateOf<Int?>(null) }

    PageList(modifier = modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
        item(key = "summary") { InPage { Summary(result, fileName, actions) } }
        if (settled.open.isNotEmpty()) {
            item(key = "unclear") { Heading(stringResource(R.string.match_unclear_title), stringResource(R.string.match_unclear_message)) }
            items(settled.open, key = { it.key }) { group -> InPage { GroupCard(group, statement, actions, open) } }
        }
        if (settled.missing.isNotEmpty()) {
            item(key = "missing") { Heading(stringResource(R.string.match_missing_title), stringResource(R.string.match_missing_message)) }
            items(settled.missing, key = { "line-${it.line.index}" }) { line -> // not UI text
                MissingRow(line, result, actions, onChange = { changedLine = line.line.index })
            }
        }
        if (settled.onlyHere.isNotEmpty()) {
            item(key = "here") { Heading(stringResource(R.string.match_here_title), stringResource(R.string.match_here_message)) }
            for (here in settled.onlyHere) {
                units(here.unit, statement, open, prefix = "here") { if (here.isAtEdge) stringResource(R.string.match_here_edge) else null } // not UI text
            }
        }
        item(key = "balance") { InPage { Balance(result, actions) } }
        // As long as a question is open, nobody can say that it is checked
        result.checkedDay?.takeIf { settled.isComplete }?.let { day ->
            item(key = "checked") {
                SwitchRow(
                    title = stringResource(R.string.match_checked_title, formatDate(LocalDays.start(day))),
                    subtitle = stringResource(R.string.match_checked_hint),
                    checked = result.isChecked,
                    onCheckedChange = actions.onChooseChecked,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        if (settled.found.isNotEmpty() || settled.corrections.isNotEmpty()) {
            item(key = "found") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeading(stringResource(R.string.match_found_title, formatCount(settled.found.size + settled.corrections.size)), Modifier.weight(1f))
                    TextButton(onClick = { showsFound = !showsFound }) {
                        Text(stringResource(if (showsFound) R.string.import_hide_rows else R.string.import_show_rows))
                    }
                }
            }
            if (showsFound) {
                for (pair in settled.found.map { it.line to it.unit } + settled.corrections.map { it.line to it.unit }) {
                    units(pair.second, statement, open, prefix = "found") { atBank(pair.first) } // not UI text
                }
            }
        }
        if (settled.beforeStart.isNotEmpty()) item(key = "before") { InPage { BeforeStart(settled.beforeStart.size) } }
        if (result.otherCurrencies.isNotEmpty()) item(key = "currencies") { InPage { OtherCurrencies(result) } }
        if (result.unreadableCount > 0) item(key = "unreadable") { InPage { Unreadable(result) } }
        item(key = "columns") {
            TextButton(onClick = actions.onChangeColumns, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.import_change_reading))
            }
        }
    }

    settled.missing.firstOrNull { it.line.index == changedLine }?.let { missing ->
        TargetDialog(
            line = missing.line,
            statement = statement,
            selected = settled.targetOf(missing.line),
            onChosen = {
                changedLine = null
                actions.onChooseTarget(missing.line.index, it)
            },
            onDismiss = { changedLine = null }
        )
    }
}

@Composable
private fun InPage(content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { content() }

@Composable
private fun Heading(title: String, message: String) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(title)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The transactions of a unit, one row each. What is said about it stands below the first. */
private fun LazyListScope.units(unit: OwnUnit, statement: Statement, open: OpenTransaction, prefix: String, more: @Composable () -> String?) {
    unit.ids.mapNotNull { statement.rows[it] }.forEachIndexed { index, row ->
        item(key = "$prefix-${row.id}") { // not UI text
            TransactionRow(
                row, onClick = { open.open(row) }, showWallet = false, date = formatDate(row.item.transaction.timestamp), more = if (index == 0) more() else null
            )
        }
    }
}

@Composable
private fun atBank(line: BankLine): String {
    val text = line.text.ifEmpty { null }
    val date = dateOf(line)
    val found = if (text == null) stringResource(R.string.match_at_bank_day, date) else stringResource(R.string.match_at_bank, text, date)
    return if (line.isPending) found + " · " + stringResource(R.string.match_pending) else found
}

@Composable
private fun dateOf(line: BankLine): String = formatDate(noonOf(line.day))

private fun noonOf(day: Long): Long = LocalDays.start(day) + LocalDays.DAY_MILLIS / 2

@Composable
private fun Summary(result: MatchResult, fileName: String, actions: MatchActions) {
    val statement = result.statement
    val settled = result.settled
    ImportCard(statement.wallet.displayName()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                formatPeriod(LocalContext.current, LocalDays.start(statement.firstDay), LocalDays.end(statement.lastDay)),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = stringResource(R.string.import_from_app, fileName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val isAllFound = settled.open.isEmpty() && settled.missing.isEmpty() && settled.onlyHere.isEmpty()
        if (isAllFound) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.symbol_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.match_all_found), style = MaterialTheme.typography.titleMedium)
            }
        }
        Column {
            listOf(
                R.string.match_count_found to settled.found.size + settled.corrections.size,
                R.string.match_unclear_title to settled.open.size,
                R.string.match_missing_title to settled.missing.size,
                R.string.match_here_title to settled.onlyHere.size
            ).filter { it.second > 0 }.forEach { (label, count) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) {}) {
                    Text(stringResource(label), modifier = Modifier.weight(1f))
                    Text(formatCount(count))
                }
            }
        }
        if (result.answeredCount > 0) TextButton(onClick = actions.onAskAgain) { Text(stringResource(R.string.match_ask_again)) }
    }
}

// Questions

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupCard(group: UnclearGroup, statement: Statement, actions: MatchActions, open: OpenTransaction) {
    // The side with fewer of them is there as a whole, whichever of the others belong to it
    var lines by rememberSaveable(group.key) { mutableStateOf(if (group.lines.size <= group.units.size) group.lines.map { it.index } else emptyList()) }
    var units by rememberSaveable(group.key) { mutableStateOf(if (group.units.size <= group.lines.size) group.units.map { it.ids.first() } else emptyList()) }
    val unit = statement.wallet.unit
    ImportCard(title = null) {
        Text(
            text = when {
                group.reason == UnclearGroup.Reason.OTHER_RATE -> stringResource(R.string.match_question_rate)
                group.reason == UnclearGroup.Reason.OTHER_AMOUNT -> stringResource(R.string.match_question_amount)
                group.reason == UnclearGroup.Reason.FOUND_BEFORE -> stringResource(R.string.match_question_before)
                group.isPair -> stringResource(R.string.match_question_far)
                else -> stringResource(R.string.match_question_several)
            },
            style = MaterialTheme.typography.titleSmall
        )
        if (group.seemsTwice) Text(stringResource(R.string.match_twice), style = MaterialTheme.typography.bodyMedium)
        Column {
            Label(stringResource(R.string.match_side_bank))
            for (line in group.lines) {
                val amount = formatSignedMoney(line.change.abs(), unit, line.change.signum() > 0)
                PlainRow(
                    title = line.text.ifEmpty { stringResource(R.string.match_no_text) },
                    detail = dateOf(line),
                    amount = amount,
                    checked = if (group.isPair) null else line.index in lines,
                    onChecked = { lines = if (it) lines + line.index else lines - line.index }
                )
            }
            Label(stringResource(R.string.match_side_here))
            for (own in group.units) {
                val row = statement.rows[own.ids.first()] ?: continue
                PlainRow(
                    title = transactionTitle(row.item),
                    detail = formatDate(row.item.transaction.timestamp),
                    amount = if (own.entries.size == 1) amountText(row) else formatSignedMoney(own.change.abs(), unit, own.change.signum() > 0),
                    checked = if (group.isPair) null else own.ids.first() in units,
                    onChecked = { units = if (it) units + own.ids.first() else units - own.ids.first() },
                    onOpen = { open.open(row) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (group.isPair) {
                FilledTonalButton(
                    onClick = { actions.onAnswerGroup(group.key, GroupAnswer(group.lines.map { it.index }.toSet(), group.units.map { it.ids.first() }.toSet())) }
                ) {
                    Text(
                        if (group.corrects) {
                            stringResource(R.string.match_same_rate, formatMoney(group.lines.single().change.abs(), unit))
                        } else {
                            stringResource(R.string.match_same)
                        }
                    )
                }
                QuietButton(onClick = { actions.onAnswerGroup(group.key, GroupAnswer()) }) { Text(stringResource(R.string.match_not_same)) }
            } else {
                FilledTonalButton(
                    onClick = { actions.onAnswerGroup(group.key, GroupAnswer(lines.toSet(), units.toSet())) },
                    enabled = lines.size == units.size
                ) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 4.dp)
)

/** A line of the bank or a transaction, with a box in front of it where there is something to choose. */
@Composable
private fun PlainRow(title: String, detail: String, amount: String, checked: Boolean?, onChecked: (Boolean) -> Unit, onOpen: (() -> Unit)? = null) {
    // With large text there is no room for a title next to an amount and a button
    val isLarge = isTextLarge()
    val description = listOf(title, amount, detail).joinToString(stringResource(R.string.list_separator))
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (checked != null) {
            Checkbox(checked = checked, onCheckedChange = onChecked, modifier = Modifier.semantics { contentDescription = description })
        }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isLarge) Text(amount, style = MaterialTheme.typography.titleSmall)
        }
        if (!isLarge) Text(amount, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
        if (onOpen != null) {
            val spoken = stringResource(R.string.cd_match_open, title)
            TextButton(onClick = onOpen, modifier = Modifier.semantics { contentDescription = spoken }) { Text(stringResource(R.string.match_open)) }
        }
    }
}

// Missing here

@Composable
private fun MissingRow(missing: MissingLine, result: MatchResult, actions: MatchActions, onChange: () -> Unit) {
    val line = missing.line
    val statement = result.statement
    val isIn = line.change.signum() > 0
    val title = line.text.ifEmpty { stringResource(R.string.match_no_text) }
    val amount = formatSignedMoney(line.change.abs(), statement.wallet.unit, isIn)
    val description = stringResource(R.string.cd_match_add, title, amount)
    Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.Top) {
        Checkbox(
            checked = result.settled.isAdded(missing),
            onCheckedChange = { actions.onChooseLine(line.index, it) },
            modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = description }
        )
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(dateOf(line), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = amount,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isIn) MaterialTheme.moneyColors.income else MaterialTheme.moneyColors.expense
                )
            }
            doubtText(missing, statement)?.let {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.symbol_info), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
            // One tap on the likely answer
            val answer = missing.doubt?.answer
            if (answer != null && !(result.settled.isAdded(missing) && result.settled.targetOf(line) == answer)) {
                FilledTonalButton(onClick = { actions.onChooseTarget(line.index, answer) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(if (answer is LineTarget.OtherHalf) R.string.match_half_yes else R.string.match_planned_yes))
                }
            }
            // The round ends of the usual shape would cut off the first letter of a text with two lines
            TextButton(onClick = onChange, shape = MaterialTheme.shapes.extraSmall, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(targetText(result.settled.targetOf(line), statement, isIn), modifier = Modifier.weight(1f, fill = false))
                Icon(painterResource(R.drawable.symbol_arrow_drop_down), contentDescription = null)
            }
        }
    }
}

/** Why the line may be here all the same. */
@Composable
private fun doubtText(missing: MissingLine, statement: Statement): String? {
    fun dayOf(id: String) = statement.rows[id]?.item?.transaction?.timestamp
    return when (val doubt = missing.doubt) {
        is Doubt.Planned -> {
            val name = nameOf(doubt.payment, statement)
            val date = formatDate(noonOf(doubt.payment.day))
            if (doubt.payment.change.compareTo(missing.line.change) == 0) {
                stringResource(R.string.match_doubt_planned, name, date)
            } else {
                stringResource(R.string.match_doubt_planned_other, name, date, formatMoney(doubt.payment.change.abs(), statement.wallet.unit))
                    // The amount stands behind a date
                    .withMarksForIsolates(LocalLayoutDirection.current == LayoutDirection.Rtl)
            }
        }
        is Doubt.CardBill -> doubt.bill.dueDay?.let { stringResource(R.string.match_doubt_card_due, doubt.bill.cardName, formatDate(noonOf(it))) }
            ?: stringResource(R.string.match_doubt_card, doubt.bill.cardName)
        is Doubt.OtherHalf -> statement.elsewhere[doubt.entryId]?.let { (wallet, time) ->
            stringResource(R.string.match_doubt_half, wallet.displayName(), formatDate(time))
        }
        is Doubt.OtherWallet -> statement.elsewhere[doubt.entryId]?.let { (wallet, time) ->
            stringResource(R.string.match_doubt_wallet, wallet.displayName(), formatDate(time))
        }
        is Doubt.SameHere -> dayOf(doubt.entryId)?.let { stringResource(R.string.match_doubt_same, formatDate(it)) }
        is Doubt.OtherDirection -> dayOf(doubt.entryId)?.let { stringResource(R.string.match_doubt_direction, formatDate(it)) }
        is Doubt.Similar -> dayOf(doubt.entryId)?.let { stringResource(R.string.match_doubt_similar, formatDate(it)) }
        Doubt.CheckedBefore -> stringResource(R.string.match_doubt_checked)
        Doubt.FirstDay -> stringResource(R.string.match_doubt_first_day)
        Doubt.Pending -> stringResource(R.string.match_doubt_pending)
        null -> statement.namedWallets[missing.line.index]?.let { id -> statement.transferWallets.firstOrNull { it.id == id } }
            ?.let { stringResource(R.string.match_doubt_transfer, it.displayName()) }
    }
}

@Composable
private fun targetText(target: LineTarget, statement: Statement, isIn: Boolean): String = when (target) {
    is LineTarget.Category -> statement.categories.firstOrNull { it.id == target.categoryId }?.displayName() ?: stringResource(R.string.category_unknown)
    is LineTarget.Planned -> stringResource(
        R.string.match_target_planned,
        statement.match.doubts.values.filterIsInstance<Doubt.Planned>().flatMap { listOf(it.payment) + it.others }.firstOrNull { it.target == target }
            ?.let { nameOf(it, statement) }.orEmpty()
    )
    is LineTarget.OtherHalf -> stringResource(R.string.match_target_half, statement.elsewhere[target.entryId]?.first?.displayName().orEmpty())
    is LineTarget.Transfer -> transferText(statement.transferWallets.firstOrNull { it.id == target.walletId }?.displayName().orEmpty(), isIn)
}

/** What the user calls a payment, or else its category. */
@Composable
private fun nameOf(payment: OpenPayment, statement: Statement): String =
    payment.name.ifBlank { categoryDisplayName(payment.categoryId, statement.categories.firstOrNull { it.id == payment.categoryId }?.name) }

@Composable
private fun transferText(wallet: String, isIn: Boolean): String =
    stringResource(if (isIn) R.string.match_transfer_from else R.string.transaction_transfer_to, wallet)

/** What a line becomes: something in a category, or a transfer with another wallet. */
@Composable
private fun TargetDialog(line: BankLine, statement: Statement, selected: LineTarget, onChosen: (LineTarget) -> Unit, onDismiss: () -> Unit) {
    val isIn = line.change.signum() > 0
    val categories = statement.categories.filter { it.type == if (isIn) TransactionType.INCOME else TransactionType.EXPENSE }
    val byId = categories.associateBy(Category::id)
    OptionDialog(
        title = stringResource(R.string.match_target_title),
        options = categories.map { category ->
            Option<LineTarget>(
                value = LineTarget.Category(category.id),
                label = category.displayName(),
                detail = category.parentId?.let { byId[it] }?.displayName(),
                leading = { CategoryAvatar(icon = category.icon, colorHex = category.color, size = 32.dp) }
            )
        }.let { options ->
            val transfers = statement.transferWallets.map { Option<LineTarget>(LineTarget.Transfer(it.id), transferText(it.displayName(), isIn)) }
            // Where the bank names one of the user's own wallets, that is the likely answer
            if (line.index in statement.namedWallets) transfers + options else options + transfers
        }.let { options ->
            // A transfer to a card is among the transfers already
            val doubt = statement.match.doubts[line.index]
            val likely = listOfNotNull(doubt?.answer?.takeIf { it !is LineTarget.Transfer }) + (doubt as? Doubt.Planned)?.others.orEmpty().map { it.target }
            likely.map { target ->
                val payment = (doubt as? Doubt.Planned)?.let { listOf(it.payment) + it.others }?.firstOrNull { it.target == target }
                Option(target, targetText(target, statement, isIn), detail = payment?.let { formatDate(noonOf(it.day)) })
            } + options
        },
        selected = selected,
        onSelected = onChosen,
        onDismiss = onDismiss
    )
}

// The end

@Composable
private fun Balance(result: MatchResult, actions: MatchActions) {
    val statement = result.statement
    val balance = result.balance
    val unit = statement.wallet.unit
    ImportCard(stringResource(R.string.match_balance_title, formatDate(LocalDays.start(statement.lastDay)))) {
        if (statement.statedBalance == null) {
            AmountField(
                value = result.answers.bank,
                onValueChange = actions.onBankChanged,
                label = stringResource(if (statement.wallet.isCard) R.string.card_bank_label else R.string.match_bank_label),
                unit = unit,
                allowNegative = true,
                imeAction = ImeAction.Done
            )
        } else {
            Fact(stringResource(R.string.match_side_bank), formatMoney(balance.bank ?: statement.statedBalance, unit))
        }
        Fact(stringResource(R.string.match_side_here), formatMoney(balance.here, unit))
        val difference = balance.difference
        if (difference != null) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (balance.isEqual) {
                    Icon(painterResource(R.drawable.symbol_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Text(
                    when {
                        balance.isEqual -> stringResource(R.string.compare_match)
                        balance.isExplained -> stringResource(R.string.match_balance_explained, formatMoney(difference.abs(), unit))
                        else -> stringResource(R.string.match_balance_differs, formatMoney(difference.abs(), unit))
                    }
                )
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun BeforeStart(count: Int) {
    ImportCard(pluralStringResource(R.plurals.match_before_title, count, formatCount(count))) {
        Text(stringResource(R.string.match_before_message))
    }
}

@Composable
private fun OtherCurrencies(result: MatchResult) {
    val count = result.otherCurrencies.values.sum()
    ImportCard(pluralStringResource(R.plurals.match_currency_title, count, formatCount(count), formatList(result.otherCurrencies.keys.toList()))) {
        Text(stringResource(R.string.match_currency_message, result.statement.wallet.currency))
    }
}

@Composable
private fun Unreadable(result: MatchResult) {
    var isShown by rememberSaveable { mutableStateOf(false) }
    ImportCard(pluralStringResource(R.plurals.match_unreadable_title, result.unreadableCount, formatCount(result.unreadableCount))) {
        TextButton(onClick = { isShown = !isShown }) {
            Text(stringResource(if (isShown) R.string.import_hide_rows else R.string.import_show_rows))
        }
        if (isShown) result.unreadable.take(MOST_ROWS_IN_CARD).forEach { ProblemRow(it) }
    }
}

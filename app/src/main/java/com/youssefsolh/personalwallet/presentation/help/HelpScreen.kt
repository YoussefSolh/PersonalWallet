package com.youssefsolh.personalwallet.presentation.help

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.sentence.SentenceWords
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.PageTitle
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

/**
 * The questions people ask, in the order in which they usually come up. An answer that names a
 * button or a screen gets the name from the app's own texts ([names]), so the two always agree.
 */
enum class HelpTopic(@StringRes val question: Int, @StringRes val answer: Int, @StringRes vararg val names: Int) {
    MISTAKE(R.string.help_mistake_question, R.string.help_mistake_answer, R.string.action_undo),
    SENTENCE(R.string.help_sentence_question, R.string.help_sentence_answer, R.string.sentence_open, R.string.sentence_example, R.string.sentence_fill_in),
    SPLIT(R.string.help_split_question, R.string.help_split_answer, R.string.split_action),
    BALANCE(R.string.help_balance_question, R.string.help_balance_answer, R.string.wallet_menu_edit),
    BUDGET(R.string.help_budget_question, R.string.help_budget_answer, R.string.planning_title),
    BILL(R.string.help_bill_question, R.string.help_bill_answer, R.string.planning_title, R.string.recurring_asks_title),
    LEFT(R.string.help_left_question, R.string.help_left_answer, R.string.settings_title, R.string.left_title),
    CARD(R.string.help_card_question, R.string.help_card_answer, R.string.card_title),
    DEBIT_CARD(R.string.help_debit_card_question, R.string.help_debit_card_answer, R.string.debit_card_add, R.string.debit_card_belongs),
    SAVINGS_ACCOUNT(R.string.help_savings_question, R.string.help_savings_answer, R.string.account_savings),
    INSTALMENTS(R.string.help_instalments_question, R.string.help_instalments_answer, R.string.card_instalments_title),
    BACKUP(R.string.help_backup_question, R.string.help_backup_answer, R.string.settings_title, R.string.settings_backup),
    NEW_PHONE(R.string.help_phone_question, R.string.help_phone_answer, R.string.settings_title, R.string.settings_backup),
    BACKUP_PASSWORD(
        R.string.help_password_question, R.string.help_password_answer,
        R.string.settings_title, R.string.settings_backup, R.string.backup_lock_row
    ),
    LOCK(R.string.help_lock_question, R.string.help_lock_answer, R.string.settings_lock),
    CURRENCY(R.string.help_currency_question, R.string.help_currency_answer, R.string.settings_title, R.string.settings_currencies),
    SECOND_RATE(
        R.string.help_second_rate_question, R.string.help_second_rate_answer,
        R.string.settings_title, R.string.settings_currencies, R.string.second_rate_use
    ),
    TRANSFER(R.string.help_transfer_question, R.string.help_transfer_answer),
    TAGS(R.string.help_tags_question, R.string.help_tags_answer, R.string.settings_title, R.string.tags_title, R.string.tag_add),
    EXPORT(
        R.string.help_export_question, R.string.help_export_answer,
        R.string.settings_title, R.string.settings_export, R.string.wallet_menu_export
    ),
    PDF(
        R.string.help_pdf_question, R.string.help_pdf_answer,
        R.string.reports_title, R.string.pdf_title, R.string.pdf_transactions_title
    ),
    DELETE(R.string.help_delete_question, R.string.help_delete_answer, R.string.settings_title, R.string.settings_delete_data),
    WHERE(R.string.help_where_question, R.string.help_where_answer);

    companion object {
        /** Without questions about what the app does not offer in this language. */
        fun shownIn(language: String): List<HelpTopic> = entries.filter { it != SENTENCE || SentenceWords.isOffered(language) }
    }
}

@Composable
fun HelpScreen(onNavigateBack: () -> Unit, onOpenReport: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(emptySet<HelpTopic>()) }
    HelpContent(
        open = open,
        onToggle = { open = if (it in open) open - it else open + it },
        onNavigateBack = onNavigateBack,
        more = { ReportAndContact(Modifier.padding(16.dp), stringResource(R.string.help_more_title), onOpenReport) }
    )
}

/** The help screen, drawn from state alone. The answers of the [open] questions are shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpContent(
    open: Set<HelpTopic>,
    onToggle: (HelpTopic) -> Unit,
    onNavigateBack: () -> Unit,
    more: @Composable () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PageTitle(stringResource(R.string.help_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .inTheMiddle()
        ) {
            HelpTopic.shownIn(LocalConfiguration.current.locales[0].language).forEach { topic ->
                Question(topic = topic, isOpen = topic in open, onToggle = { onToggle(topic) })
                HorizontalDivider()
            }
            more()
        }
    }
}

@Composable
private fun Question(topic: HelpTopic, isOpen: Boolean, onToggle: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                // Tells a screen reader whether the answer is open
                .semantics {
                    if (isOpen) collapse { onToggle(); true } else expand { onToggle(); true }
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(topic.question),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = isOpen) {
            val names = topic.names.map { stringResource(it) }.toTypedArray()
            Text(
                text = stringResource(topic.answer, *names),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            )
        }
    }
}

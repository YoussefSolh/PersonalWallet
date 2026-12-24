package com.youssefsolh.personalwallet.presentation.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle

/**
 * The report about a crash, as it would be sent, and what to do with it.
 *
 * @param onClose leaves the screen: back to where the user came from or, with [comesFirst], on to the app
 * @param comesFirst the app closed twice right after it was opened, so this is shown instead of the app
 */
@Composable
fun CrashReportScreen(viewModel: CrashReportViewModel, onClose: () -> Unit, comesFirst: Boolean = false) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) currentOnClose()
    }

    val address = Contact.address
    CrashReportContent(
        state = state,
        comesFirst = comesFirst,
        hasAddress = address != null,
        onSend = {
            val message = Contact.crashReport(context, state.report)
            // Without an address or a mail app the user chooses how to send it
            if (address == null || !Contact.mail(context, address, message)) Contact.share(context, message)
        },
        onDelete = viewModel::delete,
        onClose = onClose
    )
}

/** The report screen, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrashReportContent(
    state: CrashReportUiState,
    comesFirst: Boolean,
    hasAddress: Boolean,
    onSend: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.crash_report_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (!comesFirst) BackButton(onClose) }
            )
        },
        bottomBar = {
            // Always in reach, however long the report is
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val button = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                if (state.report.isNotEmpty()) {
                    Button(onClick = onSend, modifier = button) {
                        Text(stringResource(if (hasAddress) R.string.crash_send_mail else R.string.crash_share))
                    }
                    if (comesFirst) {
                        OutlinedButton(onClick = onClose, modifier = button) { Text(stringResource(R.string.crash_open_app)) }
                    }
                    TextButton(onClick = onDelete, modifier = button) { Text(stringResource(R.string.action_delete)) }
                } else if (comesFirst && !state.isLoading) {
                    Button(onClick = onClose, modifier = button) { Text(stringResource(R.string.crash_open_app)) }
                }
            }
        }
    ) { padding ->
        val content = Modifier
            .fillMaxSize()
            .padding(padding)
        if (state.isLoading) {
            LoadingState(content)
        } else {
            Column(
                modifier = content
                    .verticalScroll(rememberScrollState())
                    .inTheMiddle()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (comesFirst) {
                    SectionHeading(stringResource(R.string.crash_title))
                    Text(stringResource(R.string.crash_first_text), style = MaterialTheme.typography.bodyLarge)
                }
                if (state.report.isEmpty()) {
                    if (!comesFirst) Text(stringResource(R.string.crash_none), style = MaterialTheme.typography.bodyLarge)
                } else {
                    Text(stringResource(R.string.crash_report_text), style = MaterialTheme.typography.bodyLarge)
                    SectionHeading(stringResource(R.string.crash_report_whole))
                    Report(state.report)
                }
            }
        }
    }
}

/** Technical text in English, so from left to right in every language. */
@Composable
private fun Report(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium
    ) {
        SelectionContainer {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    textDirection = TextDirection.Ltr,
                    textAlign = TextAlign.Left
                ),
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

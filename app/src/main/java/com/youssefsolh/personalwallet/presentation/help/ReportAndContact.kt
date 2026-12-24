package com.youssefsolh.personalwallet.presentation.help

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What is left when nothing else helps: writing to the maker of the app, if there is an address,
 * sending the report about the last failure, if there is one, and the help pages, if there is a
 * website. Without any of them it takes no room at all.
 *
 * It works on a page that stands in for the app when it can't start: it needs neither the
 * database nor the navigation, and nothing from Hilt. For a report about an error the app has
 * caught itself, pass the error to [CrashNotes.record] first.
 */
@Composable
fun ReportAndContact(modifier: Modifier = Modifier, title: String? = null, onOpenReport: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasReport by remember { mutableStateOf(false) }
    // Looked up again on return, because the report may have been deleted meanwhile
    LifecycleResumeEffect(Unit) {
        val reading = scope.launch {
            hasReport = withContext(Dispatchers.IO) { !CrashNotes.of(context).isEmpty }
        }
        onPauseOrDispose { reading.cancel() }
    }
    ReportAndContactButtons(
        title = title,
        onOpenReport = (onOpenReport ?: {
            AppLock.expectReturn()
            context.startActivity(Intent(context, CrashReportActivity::class.java))
        }).takeIf { hasReport },
        onContact = rememberContact(),
        onOpenWebsite = rememberPage(Website.HELP),
        modifier = modifier
    )
}

/** Drawn from what is possible: null leaves a button out. */
@Composable
fun ReportAndContactButtons(
    title: String?,
    onOpenReport: (() -> Unit)?,
    onContact: (() -> Unit)?,
    onOpenWebsite: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val actions = listOf(
        R.string.contact_title to onContact,
        R.string.crash_send_report to onOpenReport,
        R.string.help_website to onOpenWebsite
    ).filter { (_, action) -> action != null }
    if (actions.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
        }
        actions.forEach { (label, action) ->
            OutlinedButton(onClick = { action?.invoke() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(label))
            }
        }
    }
}

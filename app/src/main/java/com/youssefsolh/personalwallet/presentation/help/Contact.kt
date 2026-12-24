package com.youssefsolh.personalwallet.presentation.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock

/** Something to write to the maker of the app. */
data class Message(val subject: String, val text: String)

/**
 * Writing to the maker of the app. The app itself sends nothing: it opens the user's mail app or
 * Android's share sheet with the text in it, and the user decides there.
 */
object Contact {
    /** Null as long as gradle.properties has no address. */
    val address: String? = BuildConfig.SUPPORT_EMAIL.ifEmpty { null }

    /** A mail with room for the question. Below it are the versions of the app and of Android, and nothing else. */
    fun question(context: Context) = Message(
        subject = context.getString(R.string.contact_subject, context.getString(R.string.app_name)),
        text = "\n\n\n" + context.getString(R.string.contact_versions, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE)
    )

    fun crashReport(context: Context, report: String) = Message(
        subject = context.getString(R.string.crash_subject, context.getString(R.string.app_name)),
        text = report
    )

    /** False when the phone has no mail app. */
    fun mail(context: Context, address: String, message: Message): Boolean {
        val uri = "mailto:${Uri.encode(address, "@")}?subject=${Uri.encode(message.subject)}&body=${Uri.encode(message.text)}"
        return context.open(
            Intent(Intent.ACTION_SENDTO, uri.toUri())
                // Some mail apps read the address line, others these
                .putExtra(Intent.EXTRA_SUBJECT, message.subject)
                .putExtra(Intent.EXTRA_TEXT, message.text)
        )
    }

    fun share(context: Context, message: Message) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, message.subject)
            .putExtra(Intent.EXTRA_TEXT, message.text)
        context.open(Intent.createChooser(send, message.subject))
    }
}

/** The pages of the website that belongs to the app. */
object Website {
    const val PRIVACY = "privacy.html"
    const val HELP = "support.html"

    /** Null as long as gradle.properties has no website. It is in Arabic and, for everyone else, in English. */
    fun addressOf(page: String, language: String, website: String = BuildConfig.WEBSITE): String? = when {
        website.isEmpty() -> null
        language == "ar" -> "${website.trimEnd('/')}/ar/$page"
        else -> "${website.trimEnd('/')}/$page"
    }
}

/** Opens one of the pages of [Website]. Null as long as there is no website. */
@Composable
fun rememberPage(page: String): (() -> Unit)? {
    val context = LocalContext.current
    val address = Website.addressOf(page, LocalConfiguration.current.locales[0].language) ?: return null
    return { context.openPage(address) }
}

/** Shows a page of the internet, or does nothing on a phone without a browser. */
fun Context.openPage(address: String) {
    open(Intent(Intent.ACTION_VIEW, address.toUri()))
}

private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent)
    // The user comes back from there, so there is no reason to lock the app at once
    AppLock.expectReturn()
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** What the button "Contact" does, or null as long as there is no address to write to. */
@Composable
fun rememberContact(address: String? = Contact.address): (() -> Unit)? {
    if (address == null) return null
    val context = LocalContext.current
    var hasNoMailApp by rememberSaveable { mutableStateOf(false) }
    if (hasNoMailApp) NoMailAppDialog(address, onDismiss = { hasNoMailApp = false })
    return { hasNoMailApp = !Contact.mail(context, address, Contact.question(context)) }
}

@Composable
private fun NoMailAppDialog(address: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.contact_no_mail_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.contact_no_mail_message))
                SelectionContainer { Text(text = address, style = MaterialTheme.typography.bodyLarge) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        }
    )
}

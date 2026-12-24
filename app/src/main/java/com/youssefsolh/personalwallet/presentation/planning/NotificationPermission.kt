package com.youssefsolh.personalwallet.presentation.planning

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock

/**
 * Asks for the permission to show notifications. Android 13 and later want the user's consent;
 * before that apps have it, unless it was taken away in the phone's settings. Call what this
 * returns when a reminder is switched on. [onAnswer] says whether notifications can be shown now.
 * It is false right away when Android does not ask any more, because the user said no twice.
 */
@Composable
fun rememberNotificationPermission(onAnswer: (isAllowed: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnAnswer by rememberUpdatedState(onAnswer)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { currentOnAnswer(it) }
    return remember(context, launcher) {
        {
            val isAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (isAllowed || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                currentOnAnswer(isAllowed)
            } else {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** The page of the phone's settings about this app's notifications, or about one [channel] of them. */
fun openNotificationSettings(context: Context, channel: String? = null) {
    val intent = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ->
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        channel != null -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        else -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    AppLock.expectReturn()
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

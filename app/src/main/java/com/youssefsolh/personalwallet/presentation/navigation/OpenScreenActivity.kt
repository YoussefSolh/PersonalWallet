package com.youssefsolh.personalwallet.presentation.navigation

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.youssefsolh.personalwallet.MainActivity

/**
 * Opens the app at one of the [OutsideScreen]s. It never shows a window of its own: it notes the
 * screen in [OpenRequests] and hands over to MainActivity. It is not exported, so only this app
 * can start it, with the intents that are made here.
 */
class OpenScreenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = OutsideScreen.entries.firstOrNull { it.name == intent.getStringExtra(SCREEN) }
        screen?.route?.invoke(intent.getStringExtra(ID))?.let(OpenRequests::ask)
        // The way the launcher does it, so that an app that is still open comes back as it was left
        startActivity(
            Intent.makeMainActivity(ComponentName(this, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        private const val SCREEN = "screen"
        private const val ID = "id"

        /** [id] says which one, for the screens that show one of several. */
        fun intent(context: Context, screen: OutsideScreen, id: String? = null): Intent =
            Intent(context, OpenScreenActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                // Tells the pending intents of two bills apart, which extras alone do not
                .setData(Uri.fromParts(SCREEN, "${screen.name}/${id.orEmpty()}", null))
                .putExtra(SCREEN, screen.name)
                .putExtra(ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** For a notification or the widget. */
        fun pendingIntent(context: Context, screen: OutsideScreen, id: String? = null): PendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                intent(context, screen, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}

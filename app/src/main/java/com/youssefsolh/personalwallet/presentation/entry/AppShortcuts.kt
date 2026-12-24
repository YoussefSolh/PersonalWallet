package com.youssefsolh.personalwallet.presentation.entry

import android.content.Context
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The shortcuts that appear on a long press on the app's icon.
 *
 * They are made here and not in an XML file, because Android would name those in the language of
 * the phone instead of the one chosen in the app, and would close every open screen, also a form
 * that is half filled in, when one is used.
 */
object AppShortcuts {

    /** Replaces the ones from last time. Their names change with the language. */
    fun publish(context: Context) {
        val localized = ContextCompat.getContextForLanguage(context)
        fun shortcut(id: String, @StringRes name: Int, @DrawableRes icon: Int, screen: OutsideScreen) =
            // The id stays the same for good: people can put a shortcut on their home screen
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(localized.getString(name))
                .setIcon(IconCompat.createWithResource(context, icon))
                .setIntent(OpenScreenActivity.intent(context, screen))
                .build()

        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            listOf(
                shortcut("add_expense", R.string.shortcut_add_expense, R.drawable.ic_shortcut_expense, OutsideScreen.ADD_EXPENSE),
                shortcut("add_income", R.string.shortcut_add_income, R.drawable.ic_shortcut_income, OutsideScreen.ADD_INCOME)
            )
        )
    }
}

private const val AFTER_THE_START_MS = 3_000L

/** Keeps the shortcuts up to date. They are there from the moment the app has been set up. */
@Composable
fun AppShortcutsEffect() {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        // Nobody can see them while the app opens, and Android has enough to do with that
        delay(AFTER_THE_START_MS)
        withContext(Dispatchers.IO) {
            try {
                AppShortcuts.publish(context)
            } catch (e: RuntimeException) {
                // Some phones limit them, or refuse while the screen is locked. The app works without them
                Log.w("AppShortcuts", "Publishing the shortcuts failed", e)
            }
        }
    }
}

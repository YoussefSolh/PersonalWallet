package com.youssefsolh.personalwallet.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** What a widget shows: its content, or the reason why there is none. The same reasons as in [BalanceWidgetState]. */
sealed interface WidgetState<out T> {
    data class Ready<out T>(val content: T) : WidgetState<T>
    data object Locked : WidgetState<Nothing>
    data object Hidden : WidgetState<Nothing>
    data object OpenApp : WidgetState<Nothing>
}

/** Stands before everything that a widget reads. Anything that goes wrong shows no amount. */
class WidgetGuard @Inject constructor(
    private val userPreferences: UserPreferences,
    private val hiddenAmounts: HiddenAmountsStore,
    // Lazy, so that the database is not touched at all while there is no amount to show
    private val currencyRepository: Lazy<CurrencyRepository>
) {
    /** [read] is only called when its result may be on the home screen. */
    suspend fun <T> load(read: suspend () -> T): WidgetState<T> = try {
        when {
            userPreferences.appLockEnabled.first() -> WidgetState.Locked
            hiddenAmounts.areHidden.first() -> WidgetState.Hidden
            // Not set up yet, or all data was deleted
            currencyRepository.get().getAllCurrencies().first().none { it.isDefault } -> WidgetState.OpenApp
            else -> WidgetState.Ready(read())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Widget", "Reading what a widget shows failed", e)
        WidgetState.OpenApp
    }
}

/** The sentence in place of the content. Null for [WidgetState.Ready], and while amounts are hidden: those have a sign of their own. */
@get:StringRes
internal val WidgetState<*>.message: Int?
    get() = when (this) {
        WidgetState.Locked -> R.string.widget_locked
        WidgetState.OpenApp -> R.string.widget_open_app
        WidgetState.Hidden, is WidgetState.Ready -> null
    }

/** What a tap on the widget does. Where there is nothing to see yet it opens the app like its icon does. */
internal fun WidgetState<*>.onTap(context: Context, screen: OutsideScreen): PendingIntent =
    if (this == WidgetState.OpenApp) openApp(context) else OpenScreenActivity.pendingIntent(context, screen)

internal fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)

package com.youssefsolh.personalwallet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import dagger.Lazy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

/** What the widget shows. */
sealed interface BalanceWidgetState {
    data class Balance(
        val total: BigDecimal,
        val unit: MoneyUnit,
        /** The codes of currencies that are not in [total], because they have no exchange rate. */
        val withoutRate: List<String> = emptyList()
    ) : BalanceWidgetState

    /** App lock is on. The home screen is open to anyone who holds the phone, so there is no amount. */
    data object Locked : BalanceWidgetState

    /** The user has hidden all amounts in the app. */
    data object Hidden : BalanceWidgetState

    /** The app was not set up yet, or the data could not be read. */
    data object OpenApp : BalanceWidgetState
}

/** Reads what the widget may show. Anything that goes wrong shows no amount. */
class BalanceWidgetLoader @Inject constructor(
    private val userPreferences: UserPreferences,
    private val hiddenAmounts: HiddenAmountsStore,
    // Lazy, so that the database is not touched at all while there is no amount to show
    private val getAllWallets: Lazy<GetAllWalletsUseCase>,
    private val currencyRepository: Lazy<CurrencyRepository>
) {
    suspend fun load(): BalanceWidgetState = try {
        when {
            userPreferences.appLockEnabled.first() -> BalanceWidgetState.Locked
            hiddenAmounts.areHidden.first() -> BalanceWidgetState.Hidden
            else -> balance()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("BalanceWidget", "Reading the balance failed", e)
        BalanceWidgetState.OpenApp
    }

    private suspend fun balance(): BalanceWidgetState {
        val currencies = currencyRepository.get().getAllCurrencies().first()
        val default = currencies.firstOrNull { it.isDefault } ?: return BalanceWidgetState.OpenApp
        val total = TotalBalance.of(getAllWallets.get()().first(), currencies, default)
        return BalanceWidgetState.Balance(
            total = total.amount,
            unit = default.unit,
            withoutRate = total.leftOut.map { it.currency }.distinct().sorted()
        )
    }
}

object BalanceWidgetViews {
    /**
     * In dp. In a narrower widget the button for a new expense would leave the amount so little
     * room that it had to be written very small.
     */
    const val WIDTH_WITH_BUTTON = 180

    /** [hasRoomForButton]: whether the widget is wide enough for the button that adds an expense. */
    fun build(context: Context, state: BalanceWidgetState, hasRoomForButton: Boolean = true): RemoteViews {
        // Outside an activity the language chosen in the app has to be asked for
        val localized = ContextCompat.getContextForLanguage(context)
        val locale = localized.resources.configuration.locales[0]
        val text = when (state) {
            // Whether amounts are hidden was asked before
            is BalanceWidgetState.Balance -> formatMoney(state.total, state.unit, locale, hidden = false)
            BalanceWidgetState.Hidden -> HIDDEN_AMOUNT
            BalanceWidgetState.Locked -> localized.getString(R.string.widget_locked)
            BalanceWidgetState.OpenApp -> localized.getString(R.string.widget_open_app)
        }
        val missing = (state as? BalanceWidgetState.Balance)?.withoutRate.orEmpty()
        val title = if (missing.isEmpty()) {
            localized.getString(R.string.dashboard_total_balance)
        } else {
            localized.getString(R.string.widget_total_without, formatList(missing, locale))
        }
        val hasAmount = state is BalanceWidgetState.Balance || state is BalanceWidgetState.Hidden
        val layout = if (hasAmount) R.layout.widget_balance else R.layout.widget_balance_message
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_text, text)
            // Set in every case: the home screen keeps what the last update has set
            setContentDescription(R.id.widget_text, localized.getString(R.string.amount_hidden).takeIf { state is BalanceWidgetState.Hidden })
            setOnClickPendingIntent(android.R.id.background, openApp(context))
            // It says nothing about the balance, and the form asks to unlock first, so app lock does not hide it
            val showsButton = hasRoomForButton && state !is BalanceWidgetState.OpenApp
            setViewVisibility(R.id.widget_add, if (showsButton) View.VISIBLE else View.GONE)
            setContentDescription(R.id.widget_add, localized.getString(R.string.shortcut_add_expense))
            setOnClickPendingIntent(R.id.widget_add, OpenScreenActivity.pendingIntent(context, OutsideScreen.ADD_EXPENSE))
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

/** Brings every widget on the home screen up to date. */
@Singleton
class BalanceWidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val loader: BalanceWidgetLoader,
    private val lookSettings: LookSettings
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Outlives the caller. The activity calls it when the app is left, which is when the widget comes into view. */
    fun updateSoon() {
        scope.launch { update() }
    }

    suspend fun update() {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, BalanceWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val state = loader.load()
        val fromWallpaper = lookSettings.wallpaperColors.first()
        ids.forEach { id ->
            // Zero where the home screen does not tell
            val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val hasRoom = width == 0 || width >= BalanceWidgetViews.WIDTH_WITH_BUTTON
            manager.updateAppWidget(id, BalanceWidgetViews.build(context, state, hasRoom).paint(fromWallpaper))
        }
    }

    fun updateInBackground(onDone: () -> Unit) {
        scope.launch {
            try {
                update()
            } finally {
                onDone()
            }
        }
    }
}

/** Called by the system when a widget is added, after a restart, and now and then in between. */
class BalanceWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun updater(): BalanceWidgetUpdater
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    /** The widget was made wider or narrower. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = update(context)

    private fun update(context: Context) {
        val pending = goAsync()
        EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java)
            .updater()
            .updateInBackground(onDone = pending::finish)
    }
}

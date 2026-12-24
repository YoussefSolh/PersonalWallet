package com.youssefsolh.personalwallet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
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

    /** Nobody is signed in, or the data could not be read. */
    data object OpenApp : BalanceWidgetState
}

/** Reads what the widget may show. Anything that goes wrong shows no amount. */
class BalanceWidgetLoader @Inject constructor(
    private val userPreferences: UserPreferences,
    private val authRepository: AuthRepository,
    // Lazy, so that the database is not touched at all while app lock is on
    private val getAllWallets: Lazy<GetAllWalletsUseCase>,
    private val currencyRepository: Lazy<CurrencyRepository>
) {
    suspend fun load(): BalanceWidgetState = try {
        when {
            userPreferences.appLockEnabled.first() -> BalanceWidgetState.Locked
            authRepository.restoreSession() == null -> BalanceWidgetState.OpenApp
            else -> {
                val currencies = currencyRepository.get().getAllCurrencies().first()
                val default = currencies.firstOrNull { it.isDefault }
                val total = TotalBalance.of(getAllWallets.get()().first(), currencies, default)
                BalanceWidgetState.Balance(
                    total = total.amount,
                    unit = default?.unit ?: MoneyUnit(symbol = ""),
                    withoutRate = total.leftOut.map { it.currency }.distinct().sorted()
                )
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("BalanceWidget", "Reading the balance failed", e)
        BalanceWidgetState.OpenApp
    }
}

object BalanceWidgetViews {
    fun build(context: Context, state: BalanceWidgetState): RemoteViews {
        // Outside an activity the language chosen in the app has to be asked for
        val localized = ContextCompat.getContextForLanguage(context)
        val locale = localized.resources.configuration.locales[0]
        val text = when (state) {
            is BalanceWidgetState.Balance -> MoneyFormatter.format(state.total, state.unit, locale)
            BalanceWidgetState.Locked -> localized.getString(R.string.widget_locked)
            BalanceWidgetState.OpenApp -> localized.getString(R.string.widget_open_app)
        }
        val missing = (state as? BalanceWidgetState.Balance)?.withoutRate.orEmpty()
        val title = if (missing.isEmpty()) {
            localized.getString(R.string.dashboard_total_balance)
        } else {
            localized.getString(R.string.widget_total_without, formatList(missing, locale))
        }
        val layout = if (state is BalanceWidgetState.Balance) R.layout.widget_balance else R.layout.widget_balance_message
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_text, text)
            setOnClickPendingIntent(android.R.id.background, openApp(context))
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
        val widget = ComponentName(context, BalanceWidgetProvider::class.java)
        if (manager.getAppWidgetIds(widget).isEmpty()) return
        val views = BalanceWidgetViews.build(context, loader.load())
        manager.updateAppWidget(widget, views.paint(fromWallpaper = lookSettings.wallpaperColors.first()))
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

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java)
            .updater()
            .updateInBackground(onDone = pending::finish)
    }
}

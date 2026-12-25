package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.left.LeftUntilPayDay
import com.youssefsolh.personalwallet.domain.left.ObserveLeftUseCase
import com.youssefsolh.personalwallet.presentation.navigation.OpenScreenActivity
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import dagger.Lazy
import kotlinx.coroutines.flow.first
import java.util.Locale
import javax.inject.Inject

/** What is left until pay day. [left] is null as long as nobody knows when that is. */
data class LeftOnWidget(val left: LeftUntilPayDay?)

/** Reads the same number as Home shows. */
class LeftWidgetLoader @Inject constructor(
    private val guard: WidgetGuard,
    private val observeLeft: Lazy<ObserveLeftUseCase>
) {
    suspend fun load(): WidgetState<LeftOnWidget> = guard.load { LeftOnWidget(observeLeft.get()().first().left) }
}

/** Looks like the widget with the balance, and is drawn with its layouts. */
object LeftWidgetViews {

    /** [hasRoomForButton]: whether the widget is wide enough for the button that adds an expense. */
    fun build(context: Context, state: WidgetState<LeftOnWidget>, hasRoomForButton: Boolean = true): RemoteViews {
        // Outside an activity the language chosen in the app has to be asked for
        val localized = ContextCompat.getContextForLanguage(context)
        val locale = localized.resources.configuration.locales[0]
        val left = (state as? WidgetState.Ready)?.content?.left
        val amount = when {
            // Whether amounts are hidden was asked before. What is missing is said by the title, not by a minus
            left != null -> formatMoney(left.amount.abs(), left.unit, locale, hidden = false)
            state is WidgetState.Hidden -> HIDDEN_AMOUNT
            else -> null
        }
        val layout = if (amount != null) R.layout.widget_balance else R.layout.widget_balance_message
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.widget_title, title(localized, left, locale))
            setTextViewText(R.id.widget_text, amount ?: localized.getString(state.message ?: R.string.widget_left_choose))
            // Set in every case: the home screen keeps what the last update has set
            setContentDescription(R.id.widget_text, localized.getString(R.string.amount_hidden).takeIf { state is WidgetState.Hidden })
            setOnClickPendingIntent(android.R.id.background, state.onTap(context, OutsideScreen.LEFT))
            val showsButton = hasRoomForButton && state !is WidgetState.OpenApp
            setViewVisibility(R.id.widget_add, if (showsButton) View.VISIBLE else View.GONE)
            setContentDescription(R.id.widget_add, localized.getString(R.string.shortcut_add_expense))
            setOnClickPendingIntent(R.id.widget_add, OpenScreenActivity.pendingIntent(context, OutsideScreen.ADD_EXPENSE))
        }
    }

    private fun title(localized: Context, left: LeftUntilPayDay?, locale: Locale): String {
        val isMissing = left != null && left.amount.signum() < 0
        val withoutRate = left?.withoutRate?.currencies.orEmpty()
        return if (withoutRate.isEmpty()) {
            localized.getString(if (isMissing) R.string.left_missing_title else R.string.left_title)
        } else {
            localized.getString(
                if (isMissing) R.string.widget_missing_without else R.string.widget_left_without,
                formatList(withoutRate, locale)
            )
        }
    }
}

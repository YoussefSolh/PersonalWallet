package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.usecase.GetBudgetStatusUseCase
import com.youssefsolh.personalwallet.presentation.navigation.OutsideScreen
import com.youssefsolh.personalwallet.presentation.planning.budgetName
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import dagger.Lazy
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/** The budgets that need attention first. */
data class BudgetsOnWidget(
    val unit: MoneyUnit,
    /** The most used-up one first, so those that are close to their limit are never left out for others. */
    val budgets: List<BudgetStatus>,
    /** The codes of currencies that are missing in the numbers, because they have no exchange rate. */
    val withoutRate: List<String> = emptyList()
)

class BudgetsWidgetLoader @Inject constructor(
    private val guard: WidgetGuard,
    private val getBudgetStatus: Lazy<GetBudgetStatusUseCase>
) {
    suspend fun load(now: Long = System.currentTimeMillis()): WidgetState<BudgetsOnWidget> = guard.load {
        val all = getBudgetStatus.get()(now).getOrThrow()
        BudgetsOnWidget(all.unit, all.budgets.take(BudgetsWidgetViews.MOST_ROWS), all.withoutRate)
    }
}

object BudgetsWidgetViews {
    const val MOST_ROWS = 3

    /** In dp. From here on the name of a budget and what is left of it have room beside each other. */
    const val WIDTH_FOR_ONE_LINE = 280

    // The heights in dp, as in the layouts
    private const val PADDING = 8
    private const val LOW_PADDING = 2
    private const val SIDE = 16
    private const val TITLE = 22
    private const val ROW = 34
    private const val NARROW_ROW = 44

    /** How large the widget is, in dp. */
    data class Size(val width: Int, val height: Int) {
        internal val isNarrow: Boolean get() = width < WIDTH_FOR_ONE_LINE
        private val row: Int get() = if (isNarrow) NARROW_ROW else ROW

        /** In the lowest widget there is only room for a budget. */
        internal val hasTitle: Boolean get() = height >= 2 * PADDING + TITLE + row
        internal val rows: Int
            get() = if (hasTitle) ((height - 2 * PADDING - TITLE) / row).coerceIn(1, MOST_ROWS) else 1
    }

    /** Three by two cells, as in xml/budgets_widget.xml. */
    val USUAL_SIZE = Size(width = 180, height = 110)

    fun build(context: Context, state: WidgetState<BudgetsOnWidget>, size: Size, fromWallpaper: Boolean = false): RemoteViews {
        // Outside an activity the language chosen in the app has to be asked for
        val localized = ContextCompat.getContextForLanguage(context)
        val locale = localized.resources.configuration.locales[0]
        val content = (state as? WidgetState.Ready)?.content
        val title = if (content == null || content.withoutRate.isEmpty()) {
            localized.getString(R.string.budgets_title)
        } else {
            localized.getString(R.string.widget_budgets_without, formatList(content.withoutRate, locale))
        }
        val views = if (content != null && content.budgets.isNotEmpty()) {
            RemoteViews(context.packageName, R.layout.widget_budgets).apply {
                setViewVisibility(R.id.widget_title, if (size.hasTitle) View.VISIBLE else View.GONE)
                val density = context.resources.displayMetrics.density
                val side = (SIDE * density).roundToInt()
                val above = ((if (size.hasTitle) PADDING else LOW_PADDING) * density).roundToInt()
                setViewPadding(android.R.id.background, side, above, side, above)
                // The home screen keeps the rows of the last update
                removeAllViews(R.id.widget_rows)
                content.budgets.take(size.rows).forEach { status ->
                    addView(R.id.widget_rows, row(context, localized, locale, status, content.unit, size.isNarrow).paintBudget(fromWallpaper))
                }
            }
        } else {
            message(context, localized, state)
        }
        views.setTextViewText(R.id.widget_title, title)
        views.setOnClickPendingIntent(android.R.id.background, state.onTap(context, OutsideScreen.BUDGETS))
        return views
    }

    /** The widgets without a budget in them look like the one with the balance, without its button. */
    private fun message(context: Context, localized: Context, state: WidgetState<BudgetsOnWidget>): RemoteViews {
        val isHidden = state is WidgetState.Hidden
        val content = (state as? WidgetState.Ready)?.content
        val message = state.message
            // There are some, but only in currencies without an exchange rate. The title names those
            ?: if (content != null && content.withoutRate.isNotEmpty()) R.string.widget_open_app else R.string.budgets_empty_title
        return RemoteViews(context.packageName, if (isHidden) R.layout.widget_balance else R.layout.widget_balance_message).apply {
            setTextViewText(R.id.widget_text, if (isHidden) HIDDEN_AMOUNT else localized.getString(message))
            setContentDescription(R.id.widget_text, localized.getString(R.string.amount_hidden).takeIf { isHidden })
        }
    }

    private fun row(
        context: Context,
        localized: Context,
        locale: Locale,
        status: BudgetStatus,
        unit: MoneyUnit,
        isNarrow: Boolean
    ): RemoteViews {
        // Whether amounts are hidden was asked before
        val amount = formatMoney(status.remaining.abs(), unit, locale, hidden = false)
        val layout = if (isNarrow) R.layout.widget_budget_row_narrow else R.layout.widget_budget_row
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.widget_budget_name, budgetName(status).asString(localized, drawnIcons = true))
            setTextViewText(R.id.widget_budget_rest, localized.getString(if (status.isOver) R.string.budget_over else R.string.budget_left, amount))
            setProgressBar(R.id.widget_budget_bar, FULL, (status.fraction.coerceIn(0f, 1f) * FULL).toInt(), false)
        }
    }

    private const val FULL = 1000
}

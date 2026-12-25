package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Budget
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal

/** A home screen can only draw some kinds of views, and which ones depends on the Android version. */
@RunWith(AndroidJUnit4::class)
class BalanceWidgetViewsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun textOf(state: BalanceWidgetState): String {
        var text = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = BalanceWidgetViews.build(context, state).apply(context, FrameLayout(context))
            text = view.findViewById<TextView>(R.id.widget_text).text.toString()
        }
        return text
    }

    @Test
    fun everyStateCanBeDrawn() {
        assertThat(textOf(BalanceWidgetState.Balance(BigDecimal("1234.5"), MoneyUnit("$")))).isEqualTo("$1,234.50")
        assertThat(textOf(BalanceWidgetState.Locked)).isEqualTo(context.getString(R.string.widget_locked))
        assertThat(textOf(BalanceWidgetState.OpenApp)).isEqualTo(context.getString(R.string.widget_open_app))
    }

    @Test
    fun theOtherWidgetsCanBeDrawnToo() {
        val usd = MoneyUnit("$")
        val budget = BudgetStatus(
            budget = Budget(id = "all", categoryId = Budget.ALL_SPENDING, amount = BigDecimal("100"), currency = "USD"),
            category = null, limit = BigDecimal("100"), spent = BigDecimal("55")
        )
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for (width in listOf(110, 328)) {
                val size = BudgetsWidgetViews.Size(width, 160)
                val views = BudgetsWidgetViews.build(context, WidgetState.Ready(BudgetsOnWidget(usd, listOf(budget, budget))), size)
                val view = views.paint(fromWallpaper = false).apply(context, FrameLayout(context))
                assertThat(view.findViewById<TextView>(R.id.widget_budget_rest).text.toString()).contains("$45.00")
                assertThat(view.findViewById<ViewGroup>(R.id.widget_rows).childCount).isEqualTo(2)
            }
            val unknown = LeftWidgetViews.build(context, WidgetState.Ready(LeftOnWidget(null))).apply(context, FrameLayout(context))
            assertThat(unknown.findViewById<TextView>(R.id.widget_text).text.toString()).isEqualTo(context.getString(R.string.widget_left_choose))
        }
    }
}

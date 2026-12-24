package com.youssefsolh.personalwallet.widget

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class HiddenBalanceTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun View.amount(): TextView = findViewById(R.id.widget_text)

    @Test
    fun `the widget hides the balance and shows it again`() {
        val shown = BalanceWidgetState.Balance(BigDecimal("12.5"), MoneyUnit("$"))
        val widget = BalanceWidgetViews.build(context, BalanceWidgetState.Hidden).apply(context, FrameLayout(context))
        assertThat(widget.amount().text.toString()).isEqualTo("•••")
        assertThat(widget.amount().contentDescription).isEqualTo("hidden")
        assertThat(widget.findViewById<View>(R.id.widget_add).visibility).isEqualTo(View.VISIBLE)

        // The home screen changes the widget it has instead of building a new one
        BalanceWidgetViews.build(context, shown).reapply(context, widget)
        assertThat(widget.amount().text.toString()).isEqualTo("$12.50")
        assertThat(widget.amount().contentDescription).isNull()
    }
}

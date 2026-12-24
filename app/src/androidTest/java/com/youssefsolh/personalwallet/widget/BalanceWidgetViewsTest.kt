package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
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
}

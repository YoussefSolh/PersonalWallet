package com.youssefsolh.personalwallet

import android.app.Application
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.TotalBalance
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import java.math.BigDecimal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Only for measuring. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ProbeContentTest {
    @get:Rule
    val rule = createComposeRule()

    private fun wallet(index: Int) = Wallet(
        id = "w$index", name = ("Account number $index " + "for daily things and more ".repeat(9)).take(200),
        balance = BigDecimal.TEN, currency = "USD"
    )

    @Test(timeout = 400_000)
    fun names() {
        var count by mutableIntStateOf(3)
        rule.setContent {
            HomeContent(
                state = HomeSamples.homeFull.copy(total = TotalBalance(BigDecimal.TEN, notCounted = List(count) { wallet(it) })),
                actions = HomeActions(), transactionActions = TransactionActions()
            )
        }
        timed("Home with 3 names") { rule.waitForIdle() }
        for (more in listOf(100, 1_000, 5_000, 10_000)) {
            timed("Home with $more names of 200 characters") {
                count = more
                rule.waitForIdle()
            }
        }
    }

    @Test
    fun widget() {
        val context: Application = ApplicationProvider.getApplicationContext()
        val codes = List(10_000) { ("C$it" + "X".repeat(200)).take(200) }
        val views = BalanceWidgetViews.build(context, BalanceWidgetState.Balance(BigDecimal.TEN, MoneyUnit("$"), codes))
        val parcel = android.os.Parcel.obtain()
        views.writeToParcel(parcel, 0)
        note("a widget with 10000 currencies without a rate takes ${parcel.dataSize() / 1024} kB")
        parcel.recycle()
        views.apply(context, FrameLayout(context))
    }
}

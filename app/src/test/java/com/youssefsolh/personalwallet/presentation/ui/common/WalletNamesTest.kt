package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class WalletNamesTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun wallet(name: String, kind: WalletKind) = Wallet(id = "w", name = name, balance = BigDecimal.ONE, kind = kind)

    private fun Wallet.shown(drawnIcons: Boolean): String {
        val name = shownName(drawnIcons)
        // A message says the same, also when the name is in the middle of a text
        assertThat(nameText.asString(context, drawnIcons)).isEqualTo(name)
        assertThat(uiText(R.string.transaction_transfer_to, nameText).asString(context, drawnIcons)).isEqualTo("Transfer to $name")
        return name
    }

    @Test
    fun `a goal shows its emoji only where icons are emoji`() {
        for (kind in listOf(WalletKind.SAVINGS, WalletKind.FINISHED_GOAL)) {
            val goal = wallet("🏖️ Summer holiday", kind)
            assertThat(goal.shown(drawnIcons = true)).isEqualTo("Summer holiday")
            assertThat(goal.shown(drawnIcons = false)).isEqualTo("🏖️ Summer holiday")
        }
    }

    @Test
    fun `a goal without one, and an emoji the user has typed into another name, stay as they are`() {
        assertThat(wallet("Summer holiday", WalletKind.SAVINGS).shown(drawnIcons = true)).isEqualTo("Summer holiday")
        assertThat(wallet("💳 Visa", WalletKind.CARD).shown(drawnIcons = true)).isEqualTo("💳 Visa")
        assertThat(wallet("🏦 Bank", WalletKind.NORMAL).shown(drawnIcons = true)).isEqualTo("🏦 Bank")
    }
}

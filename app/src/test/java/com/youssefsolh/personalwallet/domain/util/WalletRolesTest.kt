package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import org.junit.Test
import java.math.BigDecimal

class WalletRolesTest {

    private fun wallet(id: String, kind: WalletKind, balance: String = "0") =
        Wallet(id = id, name = id, balance = BigDecimal(balance), kind = kind)

    private val goal = wallet("goal", WalletKind.SAVINGS, "5")
    private val cash = wallet("cash", WalletKind.NORMAL, "10")
    private val done = wallet("done", WalletKind.FINISHED_GOAL, "0.00")
    private val bank = wallet("bank", WalletKind.NORMAL)
    private val all = listOf(goal, cash, done, bank)

    @Test
    fun `goals are left out of the everyday wallets`() {
        assertThat(all.everyday()).containsExactly(cash, bank).inOrder()
    }

    @Test
    fun `transfers reach open goals too, after the everyday wallets`() {
        assertThat(all.forTransfers()).containsExactly(cash, bank, goal).inOrder()
    }

    @Test
    fun `a credit card is an everyday wallet, and no goal`() {
        val card = wallet("card", WalletKind.CARD, "-50")
        assertThat(card.isCard).isTrue()
        assertThat(card.isGoal).isFalse()
        assertThat((all + card).everyday()).containsExactly(cash, bank, card).inOrder()
        assertThat((all + card).forTransfers()).containsExactly(cash, bank, card, goal).inOrder()
        assertThat(all.none { it.isCard }).isTrue()
    }

    @Test
    fun `a finished goal that has money again is open`() {
        assertThat(done.isFinishedGoal).isTrue()
        assertThat(done.isOpenGoal).isFalse()
        for (balance in listOf("0.01", "-3")) {
            val again = done.copy(balance = BigDecimal(balance))
            assertThat(again.isFinishedGoal).isFalse()
            assertThat(listOf(again).forTransfers()).containsExactly(again)
            assertThat(listOf(again).everyday()).isEmpty()
        }
    }
}

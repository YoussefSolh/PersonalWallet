package com.youssefsolh.personalwallet.screenshot

import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionDay
import com.youssefsolh.personalwallet.domain.usecase.TickedBalance
import com.youssefsolh.personalwallet.presentation.compare.CompareUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.WalletDetailUiState
import java.math.BigDecimal

/** The everyday account of [HomeSamples], compared with the bank. */
object CompareSamples {
    private val wallet = SampleData.wallets.first().copy(openingBalance = BigDecimal("1167.10"))
    private val days = HomeSamples.walletDetail.list.days

    private fun ListedTransaction.ticked(isTicked: Boolean) =
        copy(item = item.copy(transaction = item.transaction.copy(isChecked = isTicked)))

    private fun daysWith(isTicked: (id: String) -> Boolean): List<TransactionDay> =
        days.map { day -> day.copy(rows = day.rows.map { it.ticked(isTicked(it.id)) }) }

    /** Opened for the first time. */
    val start = stateOf(ticked = emptySet())

    /** Two are not ticked, and one of them is what the bank has as well. */
    val difference = stateOf(ticked = days.ids() - "shop" - "dinner").copy(bank = "2388.00").let { state ->
        state.copy(suspect = state.rows.first { it.id == "shop" })
    }

    /** What was found has to be entered or booked. */
    val missing = stateOf(ticked = days.ids()).copy(bank = "2360.00") // $4.50 were spent and not written down

    val match = stateOf(ticked = days.ids() - "shop").copy(bank = "2448.80")

    /** Both balances are the same from the start. */
    val same = start.copy(bank = start.ticked!!.withAll.toPlainString())

    /** Finished, and opened once more later. */
    val nothingOpen = stateOf(ticked = days.ids()).copy(days = emptyList())

    /** The list of the wallet, with the sign for what was compared. */
    val walletList: WalletDetailUiState = HomeSamples.walletDetail.let { state ->
        state.copy(list = state.list.copy(days = daysWith { it !in setOf("shop", "dinner") }))
    }

    private fun List<TransactionDay>.ids() = flatMap { day -> day.rows.map { it.id } }.toSet()

    private fun stateOf(ticked: Set<String>): CompareUiState {
        fun sum(rows: List<ListedTransaction>) = rows.fold(BigDecimal.ZERO) { sum, row ->
            if (row.item.isIncoming) sum + row.item.amountInWallet else sum - row.item.amountInWallet
        }
        val rows = days.flatMap { it.rows }
        val amount = wallet.openingBalance + sum(rows.filter { it.id in ticked })
        return CompareUiState(
            ticked = TickedBalance(
                wallet = wallet, amount = amount, withAll = wallet.openingBalance + sum(rows),
                tickedCount = ticked.size, openCount = rows.size - ticked.size
            ),
            days = daysWith { it in ticked },
            today = SampleData.NOW,
            isListLoaded = true
        )
    }
}

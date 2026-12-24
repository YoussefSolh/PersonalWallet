package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.youssefsolh.personalwallet.presentation.compare.CompareActions
import com.youssefsolh.personalwallet.presentation.compare.CompareContent
import com.youssefsolh.personalwallet.presentation.compare.CompareUiState
import com.youssefsolh.personalwallet.presentation.home.FilterSheetContent
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import org.junit.Test
import org.robolectric.annotation.Config

/** A wallet next to the balance at the bank. */
class ComparePicturesTest : ScreenPictures() {

    @Composable
    private fun Compare(state: CompareUiState) =
        CompareContent(state = state, actions = CompareActions(), transactionActions = TransactionActions(), onNavigateBack = {})

    @Test
    fun start() = capture("compare_start") { Compare(CompareSamples.start) }

    @Test
    fun difference() = capture("compare_difference") { Compare(CompareSamples.difference) }

    @Test
    fun differenceInArabic() = captureArabic("compare_difference") { Compare(CompareSamples.difference) }

    @Test
    fun differenceInLargeText() = captureLargeText("compare_difference") { Compare(CompareSamples.difference) }

    /** A phone held sideways. */
    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun differenceInLandscape() = capture("compare_landscape") { Compare(CompareSamples.difference) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun missing() = capture("compare_missing") { Compare(CompareSamples.missing) }

    @Test
    fun match() = capture("compare_match") { Compare(CompareSamples.match) }

    @Test
    fun matchInLargeText() = captureLargeText("compare_match") { Compare(CompareSamples.match) }

    @Test
    fun same() = capture("compare_same") { Compare(CompareSamples.same) }

    @Test
    fun nothingOpen() = capture("compare_nothing_open") { Compare(CompareSamples.nothingOpen) }

    @Composable
    private fun WalletList() = WalletDetailContent(
        state = CompareSamples.walletList, actions = WalletDetailActions(), searchActions = SearchActions(),
        transactionActions = TransactionActions(), onNavigateBack = {}, onAddTransaction = {}, onTransfer = {}, onEditWallet = {}
    )

    @Test
    fun walletList() = capture("compare_wallet_list") { WalletList() }

    @Test
    fun walletListInArabic() = captureArabic("compare_wallet_list") { WalletList() }

    @Test
    fun filters() = capture("compare_filters") {
        Surface(modifier = Modifier.fillMaxWidth()) {
            FilterSheetContent(
                state = HomeSamples.walletDetail.list.copy(filters = ListFilters(onlyUnchecked = true)),
                onFiltersChanged = {}, onDone = {}, offersWallets = false
            )
        }
    }
}

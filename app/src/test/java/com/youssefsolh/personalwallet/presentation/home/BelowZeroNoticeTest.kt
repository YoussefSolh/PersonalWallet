package com.youssefsolh.personalwallet.presentation.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal

class BelowZeroNoticeTest {

    private val wallets = MutableStateFlow(emptyList<Wallet>())

    /** The settings, in memory. */
    private val settings = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
    private val repository: WalletRepository = mockk { coEvery { getAllWallets() } returns wallets }
    private val source = BelowZeroNotice(repository, settings)

    private suspend fun notice() = source.observe().first()

    private fun wallet(name: String, balance: String, start: String = "0", kind: WalletKind = WalletKind.NORMAL) =
        Wallet(id = name, name = name, balance = BigDecimal(balance), openingBalance = BigDecimal(start), kind = kind)

    @Test
    fun `the first expense without a balance leads to the place where it is entered`() = runTest {
        wallets.value = listOf(wallet("Cash", "0"))
        assertThat(notice()).isNull()

        wallets.value = listOf(wallet("Cash", "-12.50"))

        assertThat(notice()?.title).isEqualTo(UiText.Resource(R.string.notice_below_zero_title, listOf("Cash")))
        assertThat(notice()?.destination).isEqualTo(EditWalletRoute("Cash"))
    }

    @Test
    fun `someone who has entered what there is needs no hint`() = runTest {
        // An overdraft that was entered as one
        wallets.value = listOf(wallet("Bank", "-40", start = "10"))
        assertThat(notice()).isNull()

        // A credit card next to an account
        wallets.value = listOf(wallet("Bank", "900", start = "900"), wallet("Card", "-40"))
        assertThat(notice()).isNull()
    }

    @Test
    fun `money put aside does not make up for it`() = runTest {
        wallets.value = listOf(wallet("Cash", "-100"), wallet("Trip", "100", kind = WalletKind.SAVINGS))
        assertThat(notice()).isNotNull()
    }

    @Test
    fun `once closed it stays away`() = runTest {
        wallets.value = listOf(wallet("Cash", "-12.50"))
        source.onDismissed()
        wallets.value = listOf(wallet("Cash", "-20"))
        assertThat(notice()).isNull()
    }
}

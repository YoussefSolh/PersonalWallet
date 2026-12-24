package com.youssefsolh.personalwallet.presentation.home

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.usecase.CheckBalancesUseCase
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** What the monthly check has found: the notice on Home, and the screen where a balance is put right. */
@OptIn(ExperimentalCoroutinesApi::class)
class BalanceCheckTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val store = InMemoryWalletStore()
    private val record = object : CheckRecord {
        override val result = MutableStateFlow<CheckResult?>(CheckResult(time = 1, hasWrongBalances = true))
        override suspend fun save(result: CheckResult) {
            this.result.value = result
        }
        override suspend fun update(change: (CheckResult) -> CheckResult) {
            result.value = result.value?.let(change)
        }
    }
    private val notice = DataCheckNotice(record)
    private val viewModel by lazy {
        BalanceCheckViewModel(
            CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner), record, dispatcher
        )
    }
    private val state get() = viewModel.uiState.value

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        // Nothing explains why these are not zero
        store.addWallet("cash", "5.00")
        store.addWallet("bank", "7.00")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun notice(): HomeNotice? = runBlocking { notice.observe().first() }

    @Test
    fun `the notice stays until every balance has been put right`() {
        assertThat(state.wallets.map { it.wallet.id }).containsExactly("cash", "bank")
        assertThat(notice()?.destination).isEqualTo(BalanceCheckRoute)

        viewModel.keepBalance("cash")
        assertThat(state.wallets.map { it.wallet.id }).containsExactly("bank")
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.balance_check_saved))
        assertThat(state.savingId).isNull()
        assertThat(notice()).isNotNull()

        viewModel.useHistory("bank")
        assertThat(state.wallets).isEmpty()
        assertThat(notice()).isNull()

        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("5.00"))
        assertThat(store.balanceOf("bank").signum()).isEqualTo(0)
    }

    @Test
    fun `a closed notice stays away until the next check finds something`() = runBlocking {
        notice.onDismissed()
        assertThat(notice()).isNull()

        record.save(CheckResult(time = 2, hasWrongBalances = true))
        assertThat(notice()).isNotNull()
        Unit
    }

    @Test
    fun `a damaged file leads to the backup screen`() = runBlocking {
        record.save(CheckResult(time = 2, isFileDamaged = true))

        assertThat(notice()?.destination).isEqualTo(BackupRoute)
        assertThat(notice()?.importance).isEqualTo(HomeNotice.Importance.DATA_AT_RISK)

        record.save(CheckResult(time = 3))
        assertThat(notice()).isNull()
    }

    @Test
    fun `a wallet that can not be corrected is explained and stays`() {
        store.wallets["cash"] = store.wallets.getValue("cash").copy(name = "Cash")
        viewModel
        store.failNextWalletUpdate = true

        viewModel.keepBalance("cash")

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.wallet_save_failed))
        assertThat(state.wallets).hasSize(2)
        assertThat(state.savingId).isNull()
    }

    @Test
    fun `a failed check can be tried again`() {
        val failing: CheckBalancesUseCase = mockk()
        coEvery { failing() } returns Result.failure(IllegalStateException("disk")) andThen Result.success(emptyList())
        val viewModel = BalanceCheckViewModel(failing, record, dispatcher)
        assertThat(viewModel.uiState.value.loadError).isEqualTo(UiText.Resource(R.string.balance_check_failed))

        viewModel.retry()

        assertThat(viewModel.uiState.value.loadError).isNull()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
    }
}

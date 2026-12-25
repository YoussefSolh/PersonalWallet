package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.repository.CheckRecord
import com.youssefsolh.personalwallet.domain.repository.CheckResult
import com.youssefsolh.personalwallet.domain.repository.DataMaintenance
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class CheckDataUseCaseTest {

    private val store = InMemoryWalletStore()
    private val record = object : CheckRecord {
        override val result = MutableStateFlow<CheckResult?>(null)
        override suspend fun save(result: CheckResult) {
            this.result.value = result
        }
        override suspend fun update(change: (CheckResult) -> CheckResult) {
            result.value = result.value?.let(change)
        }
    }
    private var isSound = true
    private var checks = 0
    private val cleared = mutableListOf<Long>()
    private val maintenance = object : DataMaintenance {
        override suspend fun tidyUp(now: Long): Boolean {
            checks++
            return isSound
        }
        override suspend fun clearDeleted(now: Long) { cleared += now }
    }
    private val check = CheckDataUseCase(
        maintenance,
        CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner),
        record,
        UnconfinedTestDispatcher()
    )

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test
    fun `it runs about once a month`() = runTest {
        check(now).getOrThrow()
        assertThat(record.result.value).isEqualTo(CheckResult(now))

        check(now + 29 * day).getOrThrow()
        assertThat(checks).isEqualTo(1)
        check(now + 30 * day).getOrThrow()
        assertThat(checks).isEqualTo(2)

        // The clock was set back: nobody knows how long ago the last check was
        check(now).getOrThrow()
        assertThat(checks).isEqualTo(3)
    }

    @Test
    fun `a balance that does not follow from the history is remembered`() = runTest {
        store.addWallet("cash", "5.00")
        store.wallets["cash"] = store.wallets.getValue("cash").copy(openingBalance = BigDecimal("4.00"))

        check(now).getOrThrow()

        assertThat(record.result.value).isEqualTo(CheckResult(now, hasWrongBalances = true))
    }

    @Test
    fun `a damaged file is remembered, and looked at again after a week`() = runTest {
        store.addWallet("cash", "5.00")
        isSound = false

        check(now).getOrThrow()
        // The wrong balance is not mentioned: a damaged file proves nothing
        assertThat(record.result.value).isEqualTo(CheckResult(now, isFileDamaged = true))

        record.update { it.copy(isClosed = true) }
        check(now + 6 * day).getOrThrow()
        assertThat(checks).isEqualTo(1)
        check(now + 7 * day).getOrThrow()
        assertThat(record.result.value).isEqualTo(CheckResult(now + 7 * day, isFileDamaged = true))
    }

    @Test
    fun `what was deleted long ago goes in between, but not out of a damaged file`() = runTest {
        check(now).getOrThrow()
        assertThat(cleared).isEmpty()
        check(now + day).getOrThrow()
        check(now + 2 * day).getOrThrow()
        assertThat(cleared).containsExactly(now + day, now + 2 * day).inOrder()

        isSound = false
        check(now + 40 * day).getOrThrow()
        check(now + 41 * day).getOrThrow()
        assertThat(cleared).hasSize(2)
        assertThat(checks).isEqualTo(2)
    }

    @Test
    fun `a check that fails is tried again the next time`() = runTest {
        store.addWallet("cash", "5.00")
        val failing = CheckDataUseCase(
            object : DataMaintenance {
                override suspend fun tidyUp(now: Long): Boolean = throw IllegalStateException("disk full")
                override suspend fun clearDeleted(now: Long) = Unit
            },
            CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner),
            record,
            UnconfinedTestDispatcher()
        )

        assertThat(failing(now).isFailure).isTrue()
        assertThat(record.result.value).isNull()
    }
}

package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** A currency is deleted without a question, so it has to come back exactly as it was. */
class DeleteCurrencyUseCaseTest {

    private val store = InMemoryWalletStore()
    private val delete = DeleteCurrencyUseCase(store.currencyRepository, store.runner)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.92")
    }

    @Test
    fun `it comes back as it was`() = runTest {
        val euro = store.currencies.getValue("EUR")
        val deleted = delete("EUR").getOrThrow()
        assertThat(store.currencies).doesNotContainKey("EUR")
        assertThat(delete.undo(deleted).getOrThrow()).isTrue()
        assertThat(store.currencies.getValue("EUR")).isEqualTo(euro)
    }

    /** Its rate is one to the old default currency. */
    @Test
    fun `with another default currency it stays deleted`() = runTest {
        store.addCurrency("GBP", "0.80")
        val deleted = delete("EUR").getOrThrow()
        store.currencies["USD"] = store.currencies.getValue("USD").copy(isDefault = false)
        store.currencies["GBP"] = store.currencies.getValue("GBP").copy(isDefault = true)
        assertThat(delete.undo(deleted).getOrThrow()).isFalse()
        assertThat(store.currencies).doesNotContainKey("EUR")
    }

    @Test
    fun `one that was added again in the meantime is left alone`() = runTest {
        val deleted = delete("EUR").getOrThrow()
        store.addCurrency("EUR", "0.95")
        val again = store.currencies.getValue("EUR")
        assertThat(delete.undo(deleted).getOrThrow()).isFalse()
        assertThat(store.currencies.getValue("EUR")).isEqualTo(again)
    }

    @Test
    fun `one that is not there can not be deleted`() = runTest {
        val error = delete("JPY").exceptionOrNull() as DomainException
        assertThat(error.error).isEqualTo(DomainError.CURRENCY_NOT_FOUND)
    }
}

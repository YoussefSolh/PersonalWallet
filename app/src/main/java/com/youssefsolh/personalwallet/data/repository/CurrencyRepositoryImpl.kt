package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.util.withShownSymbols
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CurrencyRepositoryImpl @Inject constructor(
    private val currencyDao: CurrencyDao,
    private val transactionRunner: TransactionRunner
) : CurrencyRepository {

    /** All of them at once, because the symbol of one depends on those of the others. */
    override fun getAllCurrencies(): Flow<List<Currency>> {
        return currencyDao.getAllCurrencies().map { entities ->
            entities.map { it.toDomain() }.withShownSymbols()
        }
    }

    override fun getDefaultCurrency(): Flow<Currency?> = getAllCurrencies().map { all -> all.firstOrNull { it.isDefault } }

    override suspend fun getDefaultCurrencySync(): Currency? = getCurrencies().firstOrNull { it.isDefault }

    override suspend fun getCurrencyByCode(code: String): Currency? = getCurrencies().firstOrNull { it.code == code }

    private suspend fun getCurrencies(): List<Currency> =
        currencyDao.getAllCurrenciesSync().map { it.toDomain() }.withShownSymbols()

    override suspend fun insertCurrency(currency: Currency) {
        currency.requireWithinLimits()
        currencyDao.insertCurrency(currency.toEntity())
    }

    override suspend fun updateCurrency(currency: Currency) {
        currency.requireWithinLimits()
        currencyDao.updateCurrency(currency.toEntity())
    }

    override suspend fun deleteCurrency(code: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            if (currencyDao.countUsesOfCurrency(code) > 0) {
                throw DomainException(DomainError.CURRENCY_IN_USE, "$code is still used and cannot be deleted")
            }
            if (currencyDao.deleteCurrency(code) == 0) {
                throw DomainException(DomainError.CURRENCY_CANNOT_BE_DELETED, "$code cannot be deleted")
            }
        }
    }
}

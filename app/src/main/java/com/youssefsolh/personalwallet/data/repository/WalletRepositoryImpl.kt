package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.dao.CurrencyDao
import com.youssefsolh.personalwallet.data.local.dao.WalletDao
import com.youssefsolh.personalwallet.data.local.entity.WalletWithCurrencySymbol
import com.youssefsolh.personalwallet.data.local.entity.toDomain
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.requireWithinLimits
import com.youssefsolh.personalwallet.domain.util.withShownSymbols
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import java.math.BigDecimal

@Singleton
class WalletRepositoryImpl @Inject constructor(
    private val walletDao: WalletDao,
    private val currencyDao: CurrencyDao,
    private val owner: DataOwner
) : WalletRepository {

    override suspend fun getAllWallets(): Flow<List<Wallet>> {
        val userId = owner.id()
        return walletDao.getAllWallets(userId).map { entities -> entities.withSymbols() }
    }

    override suspend fun getWalletById(id: String): Wallet? {
        val userId = owner.id()
        return walletDao.getWalletById(id, userId)?.let { listOf(it).withSymbols().single() }
    }

    override suspend fun insertWallet(wallet: Wallet) {
        wallet.requireWithinLimits()
        val userId = owner.id()
        walletDao.insertWallet(wallet.toEntity(userId))
    }

    override suspend fun updateWallet(wallet: Wallet) {
        // A balance from before there was a limit has to be able to get smaller, see WalletBalanceUpdater
        wallet.copy(balance = BigDecimal.ZERO, openingBalance = BigDecimal.ZERO).requireWithinLimits()
        val userId = owner.id()
        walletDao.updateWallet(wallet.toEntity(userId))
    }

    override suspend fun deleteWallet(id: String) {
        walletDao.deleteWallet(id, owner.id())
    }

    /** What a wallet's amounts are written with depends on the other currencies, see [Currency.shownSymbol]. */
    private suspend fun List<WalletWithCurrencySymbol>.withSymbols(): List<Wallet> {
        val symbols = currencyDao.getAllCurrenciesSync().map { it.toDomain() }.withShownSymbols()
            .associate { it.code to it.shownSymbol }
        return map { row -> row.toDomain().let { it.copy(currencySymbol = symbols[it.currency] ?: it.currencySymbol) } }
    }
}

package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.resultOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Gets an empty app ready: one currency, which is the default, and a first wallet.
 *
 * An app that is ready always has a default currency, because that one can't be deleted, and a
 * new database has none. So the database itself says whether this was done, and nothing else has
 * to remember it. Restoring a backup into an empty app brings a default currency too.
 */
class SetUpUseCase @Inject constructor(
    private val currencyRepository: CurrencyRepository,
    private val addCurrency: AddCurrencyUseCase,
    private val createWallet: CreateWalletUseCase,
    private val transactionRunner: TransactionRunner
) {
    suspend fun isNeeded(): Boolean = currencyRepository.getDefaultCurrencySync() == null

    /** The first wallet is for cash, and [walletName] says so in the language of the user. Doing it a second time changes nothing. */
    suspend operator fun invoke(currency: CatalogCurrency, walletName: String): Result<Unit> = resultOf {
        transactionRunner.runInTransaction {
            if (!isNeeded()) return@runInTransaction
            // The first one becomes the default
            addCurrency(
                Currency(code = currency.code, name = currency.name, symbol = currency.symbol, decimals = currency.decimals)
            ).getOrThrow()
            createWallet(
                name = walletName, initialBalance = BigDecimal.ZERO, currency = currency.code, account = AccountTerms(AccountType.CASH)
            )
        }
    }
}

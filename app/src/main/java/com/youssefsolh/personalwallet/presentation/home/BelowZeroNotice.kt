package com.youssefsolh.personalwallet.presentation.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * The first wallet starts with nothing in it, so the first expense takes the total below zero.
 * Home explains why, and leads to the place where the balance is entered.
 */
class BelowZeroNotice @Inject constructor(
    private val walletRepository: WalletRepository,
    private val settings: DataStore<Preferences>
) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = combine(belowZero(), closed()) { wallet, closed ->
        if (wallet == null || wallet.id in closed) null else noticeFor(wallet)
    }.distinctUntilChanged()

    override suspend fun onDismissed() {
        val wallet = belowZero().first() ?: return
        settings.edit { it[CLOSED] = it[CLOSED].orEmpty() + wallet.id }
    }

    /** As soon as one wallet holds something the user has entered what there is, and a credit card may be below zero. */
    private fun belowZero(): Flow<Wallet?> = flow { emitAll(walletRepository.getAllWallets()) }.map { all ->
        val wallets = all.filter { it.kind == WalletKind.NORMAL }
        wallets.firstOrNull { it.balance.signum() < 0 && it.openingBalance.signum() == 0 }
            ?.takeIf { wallets.none { wallet -> wallet.balance.signum() > 0 } }
    }

    private fun closed(): Flow<Set<String>> = settings.data.map { it[CLOSED].orEmpty() }

    private fun noticeFor(wallet: Wallet) = HomeNotice(
        importance = HomeNotice.Importance.HINT,
        title = uiText(R.string.notice_below_zero_title, wallet.name),
        text = uiText(R.string.notice_below_zero_text),
        actionLabel = uiText(R.string.notice_below_zero_action),
        destination = EditWalletRoute(wallet.id)
    )

    private companion object {
        val CLOSED = stringSetPreferencesKey("below_zero_notice_closed")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BelowZeroNoticeModule {
    @Binds
    @IntoSet
    abstract fun belowZeroNotice(notice: BelowZeroNotice): HomeNoticeSource
}

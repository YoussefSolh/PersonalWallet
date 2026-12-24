package com.youssefsolh.personalwallet.presentation.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.RateJumpRule
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * The daily update of the exchange rates left some alone, because they look wrong. It runs
 * while the user looks at Home, and the total there still goes by the old rates.
 */
class RatesToCheckNotice @Inject constructor(
    private val userPreferences: UserPreferences,
    private val currencyRepository: CurrencyRepository,
    private val settings: DataStore<Preferences>
) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = combine(ratesToCheck(), seenRates()) { rates, seen ->
        // The rate moves a little every day. That alone is no reason to come back
        val hasNews = rates.any { rate ->
            seen.none { it.code == rate.code && it.baseCode == rate.baseCode && !RateJumpRule.isJump(it.rate, rate.rate) }
        }
        if (hasNews) noticeFor(rates) else null
    }.distinctUntilChanged()

    override suspend fun onDismissed() {
        val rates = ratesToCheck().first()
        settings.edit { it[SEEN_KEY] = rates.map(SkippedRate::toText).toSet() }
    }

    private fun ratesToCheck(): Flow<List<SkippedRate>> =
        combine(userPreferences.skippedRates, currencyRepository.getAllCurrencies()) { skipped, currencies ->
            RateJumpRule.stillToCheck(skipped, currencies).map { (_, rate) -> rate }
        }

    private fun seenRates(): Flow<List<SkippedRate>> =
        settings.data.map { it[SEEN_KEY].orEmpty().mapNotNull(SkippedRate::fromText) }

    private fun noticeFor(rates: List<SkippedRate>) = HomeNotice(
        importance = HomeNotice.Importance.HINT,
        title = uiText(R.string.rates_skipped_title),
        text = uiText(R.string.rates_updated_except_skipped, rates.joinToString(", ") { it.code }),
        actionLabel = uiText(R.string.settings_currencies),
        destination = CurrenciesRoute
    )

    private companion object {
        val SEEN_KEY = stringSetPreferencesKey("exchange_rates_skipped_seen")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RatesToCheckNoticeModule {
    @Binds
    @IntoSet
    abstract fun ratesToCheckNotice(notice: RatesToCheckNotice): HomeNoticeSource
}

package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionHints
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SubscriptionHintsStore @Inject constructor(private val settings: DataStore<Preferences>) : SubscriptionHints {

    override val declined: Flow<Set<String>> = settings.data.map { it[DECLINED].orEmpty() }.distinctUntilChanged()

    override suspend fun decline(ruleId: String, existing: Set<String>) {
        settings.edit { it[DECLINED] = it[DECLINED].orEmpty().intersect(existing) + ruleId }
    }

    override suspend fun undoDecline(ruleId: String) {
        settings.edit { it[DECLINED] = it[DECLINED].orEmpty() - ruleId }
    }

    private companion object {
        val DECLINED = stringSetPreferencesKey("subscriptions_declined")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SubscriptionsModule {

    @Binds
    abstract fun bindSubscriptionHints(impl: SubscriptionHintsStore): SubscriptionHints
}

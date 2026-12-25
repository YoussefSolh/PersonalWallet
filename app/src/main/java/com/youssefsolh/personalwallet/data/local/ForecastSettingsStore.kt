package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.youssefsolh.personalwallet.domain.repository.ForecastSettings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class ForecastSettingsStore @Inject constructor(private val settings: DataStore<Preferences>) : ForecastSettings {

    override val isEstimateCounted: Flow<Boolean> = settings.data.map { it[ESTIMATE] ?: true }.distinctUntilChanged()

    override suspend fun setEstimateCounted(isCounted: Boolean) {
        settings.edit { it[ESTIMATE] = isCounted }
    }

    private companion object {
        val ESTIMATE = booleanPreferencesKey("forecast_estimate")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ForecastModule {

    @Binds
    abstract fun bindForecastSettings(impl: ForecastSettingsStore): ForecastSettings
}

package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReceiptReadingStore @Inject constructor(private val settings: DataStore<Preferences>) : ReceiptReading {

    override val isOn: Flow<Boolean> = settings.data.map { it[IS_ON] ?: true }.distinctUntilChanged()

    override suspend fun setOn(isOn: Boolean) {
        settings.edit { it[IS_ON] = isOn }
    }

    private companion object {
        val IS_ON = booleanPreferencesKey("reads_receipts")
    }
}

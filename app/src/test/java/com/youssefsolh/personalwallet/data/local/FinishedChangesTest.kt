package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FinishedChangesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val isOnHome = booleanPreferencesKey("on_home")

    /** The file of a phone that is busy: a change has to wait until [isReady]. */
    private class Slow(private val settings: DataStore<Preferences>, private val isReady: CompletableDeferred<Unit>) :
        DataStore<Preferences> by settings {
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            isReady.await()
            return settings.updateData(transform)
        }
    }

    @Test
    fun `what was switched is stored although the page closes right after the tap`() = runTest {
        val isReady = CompletableDeferred<Unit>()
        val settings = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "test.preferences_pb") }
        val store = FinishedChanges(Slow(settings, isReady))

        val change = launch(start = CoroutineStart.UNDISPATCHED) { store.edit { it[isOnHome] = false } }
        change.cancel()
        isReady.complete(Unit)
        change.cancelAndJoin()

        assertThat(store.data.first()[isOnHome]).isFalse()
    }
}

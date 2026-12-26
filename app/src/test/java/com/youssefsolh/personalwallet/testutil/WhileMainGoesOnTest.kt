package com.youssefsolh.personalwallet.testutil

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WhileMainGoesOnTest {

    private val settings = ApplicationProvider.getApplicationContext<Context>().dataStore
    private val count = intPreferencesKey("while_main_goes_on")

    @Test
    fun `a change of the settings gets through behind one that needs the main thread`() {
        // It begins here and now, and can only end on the main thread
        CoroutineScope(Dispatchers.Main).launch(start = CoroutineStart.UNDISPATCHED) { settings.edit { it[count] = 1 } }
        // Whoever holds the main thread waits in vain
        assertThat(runBlocking { withTimeoutOrNull(1_000) { settings.edit { it[count] = 2 } } }).isNull()

        whileMainGoesOn { settings.edit { it[count] = 3 } }
        assertThat(whileMainGoesOn { settings.data.first() }[count]).isEqualTo(3)
    }
}

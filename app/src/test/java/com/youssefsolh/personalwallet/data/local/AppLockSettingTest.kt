package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** With a real settings file, which starts empty again when it is damaged, like the one of the app. */
class AppLockSettingTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var settingsFile: File
    private lateinit var note: File

    @Before
    fun setup() {
        settingsFile = File(folder.root, "settings.preferences_pb")
        note = File(folder.root, "app_lock")
    }

    /** One run of the app. The settings are read from the file once and then kept in memory. */
    private fun <T> start(block: suspend AppLockSetting.() -> T): T = runBlocking {
        val job = Job()
        val settings: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(Dispatchers.IO + job)
        ) { settingsFile }
        AppLockSetting(settings, booleanPreferencesKey("lock")) { note }.block().also { job.cancelAndJoin() }
    }

    private fun isOn(): Boolean = start { enabled.first() }

    private fun damageSettings() = settingsFile.writeBytes(ByteArray(64) { -1 })

    @Test
    fun `the lock is off until it is turned on`() {
        assertThat(isOn()).isFalse()
        start { set(true) }
        assertThat(isOn()).isTrue()
        start { set(false) }
        assertThat(isOn()).isFalse()
    }

    @Test
    fun `damaged settings do not turn the lock off`() {
        start { set(true) }
        damageSettings()
        assertThat(isOn()).isTrue()
        // Nor at any start after that
        assertThat(isOn()).isTrue()
    }

    @Test
    fun `settings that lost their content do not turn the lock off either`() {
        start { set(true) }
        settingsFile.writeBytes(ByteArray(0))
        assertThat(isOn()).isTrue()
        settingsFile.delete()
        assertThat(isOn()).isTrue()
    }

    @Test
    fun `damaged settings do not turn the lock on`() {
        start { set(true) }
        start { set(false) }
        damageSettings()
        assertThat(isOn()).isFalse()
    }

    @Test
    fun `after the damage the lock can be turned off`() {
        start { set(true) }
        damageSettings()
        start { set(false) }
        assertThat(isOn()).isFalse()
    }

    @Test
    fun `a lock turned on before there was a note gets one at the next start`() {
        start { set(true) }
        note.delete()
        assertThat(isOn()).isTrue()
        damageSettings()
        assertThat(isOn()).isTrue()
    }

    @Test
    fun `the settings count, whatever the note says`() {
        start { set(false) }
        note.createNewFile()
        assertThat(isOn()).isFalse()
        damageSettings()
        assertThat(isOn()).isFalse()
    }
}

package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What "Delete all my data" leaves in the settings file. */
@RunWith(RobolectricTestRunner::class)
class ForgottenSettingsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `how the app looks and whether it is locked stay, everything else is forgotten`() = runBlocking {
        val store = context.dataStore
        val preferences = UserPreferences(context, store)
        val look = LookSettings(store, preferences.themeMode, CoroutineScope(Dispatchers.Unconfined))
        preferences.setThemeMode(ThemeMode.DARK)
        look.setWallpaperColors(true)
        look.setDrawnIcons(false)
        preferences.setAppLockEnabled(true)
        HiddenAmountsStore(context, store).setHidden(true)
        preferences.setAutoRates(true)
        preferences.setRatesUpdatedAt(5L, emptyList())

        preferences.forgetEverything()

        assertThat(look.look.first { it != null }).isEqualTo(Look(ThemeMode.DARK, wallpaperColors = true, drawnIcons = false))
        assertThat(preferences.appLockEnabled.first()).isTrue()
        assertThat(HiddenAmountsStore(context, store).areHidden.first()).isFalse()
        assertThat(store.data.first().asMap()).hasSize(4)
    }
}

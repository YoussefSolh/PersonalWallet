package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class LookSettingsTest {

    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test
    fun `colours from the wallpaper are off until they are switched on`() = runTest(UnconfinedTestDispatcher()) {
        val settings = LookSettings(MemoryStore(), flowOf(ThemeMode.DARK), backgroundScope)
        assertThat(settings.look.value).isEqualTo(Look(ThemeMode.DARK, wallpaperColors = false))

        settings.setWallpaperColors(true)
        assertThat(settings.look.value).isEqualTo(Look(ThemeMode.DARK, wallpaperColors = true))
    }

    @Test
    fun `icons are drawn until emoji are chosen`() = runTest(UnconfinedTestDispatcher()) {
        val settings = LookSettings(MemoryStore(), flowOf(ThemeMode.SYSTEM), backgroundScope)
        assertThat(settings.look.value!!.drawnIcons).isTrue()

        settings.setDrawnIcons(false)
        assertThat(settings.look.value!!.drawnIcons).isFalse()
    }

    @Test
    fun `the look is unknown until both settings have been read`() = runTest(UnconfinedTestDispatcher()) {
        val themeMode = MutableSharedFlow<ThemeMode>()
        val settings = LookSettings(MemoryStore(), themeMode, backgroundScope)
        assertThat(settings.look.value).isNull()

        themeMode.emit(ThemeMode.LIGHT)
        assertThat(settings.look.value).isEqualTo(Look(ThemeMode.LIGHT))
    }

    @Test
    fun `settings that can't be read give the usual look`() = runTest(UnconfinedTestDispatcher()) {
        val broken: Flow<ThemeMode> = flow { throw IOException("disk") }
        assertThat(LookSettings(MemoryStore(), broken, backgroundScope).look.value).isEqualTo(Look())
    }
}

package com.youssefsolh.personalwallet.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** How the app looks, as chosen in Settings. [wallpaperColors] counts from Android 12 on. Without [drawnIcons] categories have emoji. */
data class Look(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val wallpaperColors: Boolean = false,
    val drawnIcons: Boolean = true
)

@Singleton
class LookSettings internal constructor(
    private val store: DataStore<Preferences>,
    themeMode: Flow<ThemeMode>,
    scope: CoroutineScope
) {
    @Inject
    constructor(store: DataStore<Preferences>, userPreferences: UserPreferences) :
        this(store, userPreferences.themeMode, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * Null only until it has been read for the first time. It is kept as long as the app runs, so a
     * screen that is built anew, as after a rotation, has the right colours from its first frame.
     */
    val look: StateFlow<Look?> = combine(themeMode, store.data) { mode, settings ->
        Look(themeMode = mode, wallpaperColors = settings[WALLPAPER_COLORS] ?: false, drawnIcons = settings[DRAWN_ICONS] ?: true)
    }
        .catch {
            Log.w(TAG, "Reading the look failed", it)
            emit(Look())
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val wallpaperColors: Flow<Boolean> = look.filterNotNull().map { it.wallpaperColors }

    suspend fun setWallpaperColors(enabled: Boolean) {
        store.edit { it[WALLPAPER_COLORS] = enabled }
    }

    suspend fun setDrawnIcons(drawn: Boolean) {
        store.edit { it[DRAWN_ICONS] = drawn }
    }

    companion object {
        private const val TAG = "LookSettings"
        internal val WALLPAPER_COLORS = booleanPreferencesKey("wallpaper_colors")
        internal val DRAWN_ICONS = booleanPreferencesKey("drawn_icons")
    }
}

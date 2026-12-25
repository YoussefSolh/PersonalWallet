package com.youssefsolh.personalwallet.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import com.youssefsolh.personalwallet.data.local.Look
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.ui.HoldStartScreen

private val LocalMoneyColors = staticCompositionLocalOf { LightMoneyColors }
/** Whether categories and goals have drawn icons, or the emoji they are saved with. */
val LocalDrawnIcons = staticCompositionLocalOf { true }

private val LocalChartColors = staticCompositionLocalOf { LightChartColors }

/** The colours for income, expense and transfer amounts in the current theme. */
val MaterialTheme.moneyColors: MoneyColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMoneyColors.current

/** The colours for the bars of a chart in the current theme. */
val MaterialTheme.chartColors: ChartColors
    @Composable
    @ReadOnlyComposable
    get() = LocalChartColors.current

@RequiresApi(Build.VERSION_CODES.S)
internal fun wallpaperColorScheme(context: Context, darkTheme: Boolean): ColorScheme =
    if (darkTheme) {
        dynamicDarkColorScheme(context).arrangedForDark(outline = Color(context.getColor(android.R.color.system_neutral2_400)))
    } else {
        dynamicLightColorScheme(context).arrangedForLight()
    }

/** The theme in the [look] chosen in Settings. While that is still being read (null) the start screen stays. */
@Composable
fun PersonalWalletTheme(look: Look?, content: @Composable () -> Unit) {
    if (look == null) HoldStartScreen()
    PersonalWalletTheme(
        themeMode = look?.themeMode ?: ThemeMode.SYSTEM,
        dynamicColor = look?.wallpaperColors ?: false,
        drawnIcons = look?.drawnIcons ?: true,
        content = content
    )
}

@Composable
fun PersonalWalletTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    drawnIcons: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemInDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemInDarkTheme
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> wallpaperColorScheme(LocalContext.current, darkTheme)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // The system knows only its own theme. Behind the app has to be the one chosen in the app
            window.setBackgroundDrawable(colorScheme.background.toArgb().toDrawable())
            // The system bars are transparent, so their icons have to contrast with the app's own theme
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalMoneyColors provides if (darkTheme) DarkMoneyColors else LightMoneyColors,
        LocalChartColors provides if (darkTheme) DarkChartColors else LightChartColors,
        LocalIsDark provides darkTheme,
        LocalDrawnIcons provides drawnIcons,
        // With a keyboard: a ring around what has the focus. Material's own light shade is hard to see
        LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = Shapes,
            typography = Typography,
            content = content
        )
    }
}

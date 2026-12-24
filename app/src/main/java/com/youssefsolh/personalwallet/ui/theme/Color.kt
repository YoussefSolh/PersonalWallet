package com.youssefsolh.personalwallet.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/*
 * The app has one green. The launcher icon, the start screen and the widget take it from
 * values/colors.xml; everything here is derived from it. ThemeColorsTest compares the two places,
 * and checks the contrast of every text and symbol colour on every surface it can be drawn on.
 */
internal val Brand = Color(0xFF0B5E45)

/** The lighter of the two tones in the mark, and the green of the dark theme. */
internal val Mint = Color(0xFF8CDCB9)
internal val OnMint = Color(0xFF003827)

/** What is selected: tabs, chips and the quieter buttons. The two swap places in the dark theme. */
private val SoftGreen = Color(0xFFCFE8DB)
private val OnSoftGreen = Color(0xFF0C3427)

private val Amber = Color(0xFFFFE4C0)
private val OnAmber = Color(0xFF3A2600)

/*
 * How the roles are used in both themes:
 * - surface is the ground, with a hint of green. A card (surfaceContainerHighest, which is what
 *   Card() takes) is the lightest thing on it: white in the light theme. The bars at the edges and
 *   menus (surfaceContainer) are in between. Dialogs and sheets (surfaceContainerHigh and Low) are a
 *   ground of their own, on which a card, or the dial of a clock, still stands out.
 * - What belongs to the user is on a Card(): wallets, transactions, reports, and the steps of an
 *   import or export. An OutlinedCard(), which is only a frame on the ground, groups settings.
 * - primaryContainer is the brand's green in both, with white on it: the balance card and the main
 *   button look like the icon and the widget.
 * - tertiary is amber, for what wants attention but is not a mistake. error is for real problems.
 */
internal val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Brand,
    onPrimaryContainer = Color.White,
    inversePrimary = Mint,
    secondary = Color(0xFF436354),
    onSecondary = Color.White,
    secondaryContainer = SoftGreen,
    onSecondaryContainer = OnSoftGreen,
    tertiary = Color(0xFF795200),
    onTertiary = Color.White,
    tertiaryContainer = Amber,
    onTertiaryContainer = OnAmber,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF2F6F3),
    onBackground = Color(0xFF161D1A),
    surface = Color(0xFFF2F6F3),
    onSurface = Color(0xFF161D1A),
    surfaceVariant = Color(0xFFDBE4DE),
    onSurfaceVariant = Color(0xFF46514B),
    surfaceTint = Brand,
    inverseSurface = Color(0xFF2B322E),
    inverseOnSurface = Color(0xFFEDF2EE),
    outline = Color(0xFF6D7872),
    outlineVariant = Color(0xFFC2CCC6),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4EAE6),
    surfaceContainerLowest = Color(0xFFE9EEEA),
    surfaceContainerLow = Color(0xFFEDF2EE),
    surfaceContainer = Color(0xFFFBFDFB),
    surfaceContainerHigh = Color(0xFFEFF3F0),
    surfaceContainerHighest = Color.White,
    primaryFixed = SoftGreen,
    primaryFixedDim = Mint,
    onPrimaryFixed = OnSoftGreen,
    onPrimaryFixedVariant = Brand,
    secondaryFixed = SoftGreen,
    secondaryFixedDim = Color(0xFFB0CCBE),
    onSecondaryFixed = OnSoftGreen,
    onSecondaryFixedVariant = Color(0xFF28493B),
    tertiaryFixed = Amber,
    tertiaryFixedDim = Color(0xFFF2BF6B),
    onTertiaryFixed = OnAmber,
    onTertiaryFixedVariant = Color(0xFF5A4000)
)

internal val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = OnMint,
    primaryContainer = Brand,
    onPrimaryContainer = Color.White,
    inversePrimary = Brand,
    secondary = Color(0xFFB0CCBE),
    onSecondary = Color(0xFF1C352A),
    secondaryContainer = Color(0xFF28493B),
    onSecondaryContainer = SoftGreen,
    tertiary = Color(0xFFF2BF6B),
    onTertiary = Color(0xFF402D00),
    tertiaryContainer = Color(0xFF5A4000),
    onTertiaryContainer = Color(0xFFFFE0B2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1512),
    onBackground = Color(0xFFE0E5E1),
    surface = Color(0xFF0F1512),
    onSurface = Color(0xFFE0E5E1),
    surfaceVariant = Color(0xFF3C4742),
    onSurfaceVariant = Color(0xFFBEC9C2),
    surfaceTint = Mint,
    inverseSurface = Color(0xFFE0E5E1),
    inverseOnSurface = Color(0xFF2B322E),
    outline = Color(0xFF88938C),
    outlineVariant = Color(0xFF46524C),
    scrim = Color.Black,
    surfaceBright = Color(0xFF353B38),
    surfaceDim = Color(0xFF0F1512),
    surfaceContainerLowest = Color(0xFF0A0F0D),
    surfaceContainerLow = Color(0xFF151B18),
    surfaceContainer = Color(0xFF181F1C),
    surfaceContainerHigh = Color(0xFF171E1A),
    surfaceContainerHighest = Color(0xFF212925),
    // These are the same in every theme
    primaryFixed = LightColorScheme.primaryFixed,
    primaryFixedDim = LightColorScheme.primaryFixedDim,
    onPrimaryFixed = LightColorScheme.onPrimaryFixed,
    onPrimaryFixedVariant = LightColorScheme.onPrimaryFixedVariant,
    secondaryFixed = LightColorScheme.secondaryFixed,
    secondaryFixedDim = LightColorScheme.secondaryFixedDim,
    onSecondaryFixed = LightColorScheme.onSecondaryFixed,
    onSecondaryFixedVariant = LightColorScheme.onSecondaryFixedVariant,
    tertiaryFixed = LightColorScheme.tertiaryFixed,
    tertiaryFixedDim = LightColorScheme.tertiaryFixedDim,
    onTertiaryFixed = LightColorScheme.onTertiaryFixed,
    onTertiaryFixedVariant = LightColorScheme.onTertiaryFixedVariant
)

/**
 * Android's colours from the wallpaper, put to the same use as the app's own: a tinted ground with
 * lighter cards on it, and one strong card. No surface is so dark that text could not be read on it.
 */
internal fun ColorScheme.arrangedForLight(): ColorScheme = copy(
    primaryContainer = primary,
    onPrimaryContainer = onPrimary,
    background = surfaceContainerLow,
    surface = surfaceContainerLow,
    surfaceBright = surfaceContainerLowest,
    surfaceDim = surfaceContainer,
    surfaceContainerLowest = surfaceContainer,
    surfaceContainerLow = surfaceContainer,
    surfaceContainer = surfaceBright,
    surfaceContainerHigh = surfaceContainer,
    surfaceContainerHighest = surfaceContainerLowest
)

/** The same for the dark theme, where Android 14's own [outline] is hard to see. */
internal fun ColorScheme.arrangedForDark(outline: Color): ColorScheme = copy(
    outline = outline,
    surfaceBright = surfaceContainerHigh,
    surfaceContainerHigh = surfaceContainer,
    surfaceContainerHighest = surfaceContainerHigh
)

/**
 * Colours that carry meaning for money and so do not follow the wallpaper: money in is the app's
 * green, money out a burnt orange. A transfer between wallets is neither, and stays neutral.
 *
 * The green leans towards blue and the orange towards yellow, and one is darker than the other, so
 * they stay apart for people who can't tell red from green. An amount still always has its sign or
 * a word next to it. The orange is not the red of an error: spending money is not a mistake.
 */
@Immutable
data class MoneyColors(
    val income: Color,
    val expense: Color,
    val transfer: Color
)

val LightMoneyColors = MoneyColors(
    income = Brand,
    expense = Color(0xFFAB4B06),
    transfer = Color(0xFF46514B)
)

val DarkMoneyColors = MoneyColors(
    income = Color(0xFF9BE0C0),
    expense = Color(0xFFFF9A5E),
    transfer = Color(0xFFBEC9C2)
)

/**
 * Colours for the bars of a chart: money in and money out. A bar is a filled shape, so it needs
 * less contrast with the card behind it (3:1) than text does and can be a livelier tone. A chart
 * draws the two kinds of bars differently and names them in a legend, so colour is never the only cue.
 */
@Immutable
data class ChartColors(
    val income: Color,
    val expense: Color,
    /** The bar of a budget that is nearly used up. As dark as its text has to be, amber would be brown. */
    val attention: Color
)

val LightChartColors = ChartColors(
    income = Brand,
    expense = Color(0xFFCB5A08),
    attention = Color(0xFFB87400)
)

val DarkChartColors = ChartColors(
    income = Color(0xFF87D6B3),
    expense = Color(0xFFE0783A),
    attention = Color(0xFFF2BF6B)
)

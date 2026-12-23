package com.youssefsolh.personalwallet.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Brand colours. The "40" tones are for the light theme and the "80" tones for the
// dark one; each keeps at least 4.5:1 contrast with the text drawn on it.
val Green40 = Color(0xFF006D3B)
val Teal40 = Color(0xFF006A63)
val Blue40 = Color(0xFF0369A1)

val Green80 = Color(0xFF7FD4A8)
val Teal80 = Color(0xFF78D5D7)
val Blue80 = Color(0xFF9DD9F3)

/**
 * Colours that carry meaning for money and so must not follow the wallpaper: money in
 * is green, money out is red, a transfer between wallets is blue. Each is readable as
 * text on the theme's surfaces.
 */
@Immutable
data class MoneyColors(
    val income: Color,
    val expense: Color,
    val transfer: Color
)

val LightMoneyColors = MoneyColors(
    income = Color(0xFF006D3B),
    expense = Color(0xFFBA1A1A),
    transfer = Color(0xFF0369A1)
)

val DarkMoneyColors = MoneyColors(
    income = Color(0xFF7FD4A8),
    expense = Color(0xFFFFB4AB),
    transfer = Color(0xFF9DD9F3)
)

/**
 * Colours for the bars of a chart: money in and money out. They are not the text
 * colours above: a bar is a filled shape, and needs a tone that stands out from the
 * card behind it without glaring on it.
 *
 * Each pair was checked on the card colour the charts are drawn on (the theme's
 * surfaceContainerLow): at least 3:1 contrast with the card, and far enough apart in
 * lightness as well as hue to be told apart with red-green colour blindness. A chart
 * still names its bars in a legend, so colour is never the only cue. Check a new
 * colour the same way before changing one.
 */
@Immutable
data class ChartColors(
    val income: Color,
    val expense: Color
)

val LightChartColors = ChartColors(
    income = Color(0xFF269B7E),
    expense = Color(0xFFBA1A1A)
)

val DarkChartColors = ChartColors(
    income = Color(0xFF4CB589),
    expense = Color(0xFFCF3D36)
)

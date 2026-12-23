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

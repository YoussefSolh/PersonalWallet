package com.youssefsolh.personalwallet.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** A quiet ground and the colour of what is drawn on it. */
@Immutable
data class TonalColors(val container: Color, val content: Color)

/**
 * The colours for the icons of categories. A category may have any colour, and side by side they
 * were a rainbow that drew more attention than the amounts. So each is shown as the nearest of
 * these: all equally light and equally strong, with a contrast of at least 4.5 between the two
 * colours of a pair. ThemeColorsTest checks that. They mean something, so they do not follow the wallpaper.
 */
enum class Tone(internal val light: TonalColors, internal val dark: TonalColors) {
    RED(tonal(0xFFFFD9D5, 0xFF862726), tonal(0xFF572825, 0xFFFEC8C3)),
    ORANGE(tonal(0xFFFFDBC3, 0xFF773A00), tonal(0xFF532D0F, 0xFFFFCBA9)),
    YELLOW(tonal(0xFFF1E2BA, 0xFF5F4A04), tonal(0xFF463602, 0xFFECD69B)),
    GREEN(tonal(0xFFCDEDCD, 0xFF045E17), tonal(0xFF1E4120, 0xFFB7E6B7)),
    TEAL(tonal(0xFFB9EFEE, 0xFF055959), tonal(0xFF004141, 0xFF97E9E8)),
    BLUE(tonal(0xFFCFE6FE, 0xFF014F8A), tonal(0xFF183A5B, 0xFFBADBFE)),
    PURPLE(tonal(0xFFE7DDFE, 0xFF593888), tonal(0xFF3E2F57, 0xFFDECEFE)),
    PINK(tonal(0xFFFFD6E8, 0xFF7E2757), tonal(0xFF52273D, 0xFFFEC4DE)),
    GRAY(tonal(0xFFDFE4E1, 0xFF46504A), tonal(0xFF343936, 0xFFD2D9D5));

    /** For the current theme. */
    val colors: TonalColors
        @Composable
        @ReadOnlyComposable
        get() = if (LocalIsDark.current) dark else light

    companion object {
        /** The one that comes nearest to [color]. */
        fun nearest(color: Color): Tone {
            val max = maxOf(color.red, color.green, color.blue)
            val strength = max - minOf(color.red, color.green, color.blue)
            val hue = when {
                strength == 0f -> 0f
                max == color.red -> 60 * (color.green - color.blue) / strength
                max == color.green -> 60 * (color.blue - color.red) / strength + 120
                else -> 60 * (color.red - color.green) / strength + 240
            }.mod(360f)
            return when {
                // A weak red or orange is a brown, any other weak colour a grey
                strength < (if (hue < 45) 0.1f else 0.2f) -> GRAY
                hue < 12 -> RED
                hue < 40 -> ORANGE
                hue < 70 -> YELLOW
                hue < 155 -> GREEN
                hue < 195 -> TEAL
                hue < 245 -> BLUE
                hue < 315 -> PURPLE
                hue < 350 -> PINK
                else -> RED
            }
        }
    }
}

private fun tonal(container: Long, content: Long) = TonalColors(Color(container), Color(content))

/** Whether the theme in use is the dark one, which is not always the one of the phone. */
internal val LocalIsDark = staticCompositionLocalOf { false }

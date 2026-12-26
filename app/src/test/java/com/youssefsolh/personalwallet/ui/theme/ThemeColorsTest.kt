package com.youssefsolh.personalwallet.ui.theme

import android.content.Context
import androidx.annotation.ColorRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.math.sqrt

/** What Color.kt promises: enough contrast everywhere, and income and expense that everyone can tell apart. */
@RunWith(RobolectricTestRunner::class)
class ThemeColorsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** WCAG 2, level AA. */
    private val forText = 4.5f
    private val forSymbols = 3f

    private class Look(val name: String, val scheme: ColorScheme, val money: MoneyColors, val chart: ChartColors)

    /**
     * Android's colours stand for every wallpaper: contrast depends on how light a colour is, and
     * for each role that is the same whatever the wallpaper.
     */
    private val looks = listOf(
        Look("light", LightColorScheme, LightMoneyColors, LightChartColors),
        Look("dark", DarkColorScheme, DarkMoneyColors, DarkChartColors),
        Look("light from wallpaper", wallpaperColorScheme(context, darkTheme = false), LightMoneyColors, LightChartColors),
        Look("dark from wallpaper", wallpaperColorScheme(context, darkTheme = true), DarkMoneyColors, DarkChartColors)
    )

    private fun ColorScheme.surfaces() = mapOf(
        "background" to background,
        "surface" to surface,
        "surfaceBright" to surfaceBright,
        "surfaceDim" to surfaceDim,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest
    )

    private fun contrast(one: Color, other: Color): Float {
        val (darker, lighter) = listOf(one.luminance(), other.luminance()).sorted()
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun assertContrast(what: String, ink: Color, paper: Color, atLeast: Float) {
        assertWithMessage("contrast of %s", what).that(contrast(ink, paper)).isAtLeast(atLeast)
    }

    /** A new version of Material may bring new roles, and what is left out gets its purple default. */
    @Test
    fun `every role has a colour of the app`() {
        listOf(LightColorScheme to lightColorScheme(), DarkColorScheme to darkColorScheme()).forEach { (ours, defaults) ->
            val default = defaults.roles()
            assertThat(default.size).isAtLeast(40)
            ours.roles().forEach { (role, color) ->
                val isNeutral = default.getValue(role) in listOf(Color.White, Color.Black)
                if (!isNeutral) assertWithMessage(role).that(color).isNotEqualTo(default.getValue(role))
            }
        }
    }

    private fun ColorScheme.roles(): Map<String, Color> = ColorScheme::class.java.methods
        .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == Long::class.javaPrimitiveType }
        .associate { it.name.removePrefix("get").substringBefore('-') to Color((it.invoke(this) as Long).toULong()) }

    @Test
    fun `text on a coloured surface can be read`() = looks.forEach { look ->
        with(look.scheme) {
            mapOf(
                "primary" to (onPrimary to primary),
                "primaryContainer" to (onPrimaryContainer to primaryContainer),
                "secondary" to (onSecondary to secondary),
                "secondaryContainer" to (onSecondaryContainer to secondaryContainer),
                "tertiary" to (onTertiary to tertiary),
                "tertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
                "error" to (onError to error),
                "errorContainer" to (onErrorContainer to errorContainer),
                "surfaceVariant" to (onSurfaceVariant to surfaceVariant),
                "inverseSurface" to (inverseOnSurface to inverseSurface),
                "a button in a message" to (inversePrimary to inverseSurface)
            ).forEach { (role, colors) ->
                assertContrast("${look.name}, $role", ink = colors.first, paper = colors.second, atLeast = forText)
            }
        }
    }

    @Test
    fun `text can be read on every surface`() = looks.forEach { look ->
        val inks = with(look.scheme) {
            mapOf(
                "onSurface" to onSurface,
                "onSurfaceVariant" to onSurfaceVariant,
                "primary" to primary,
                "tertiary" to tertiary,
                "error" to error,
                "income" to look.money.income,
                "expense" to look.money.expense,
                "transfer" to look.money.transfer
            )
        }
        look.scheme.surfaces().forEach { (surface, paper) ->
            inks.forEach { (name, ink) -> assertContrast("${look.name}, $name on $surface", ink, paper, forText) }
        }
    }

    @Test
    fun `frames, symbols and bars stand out from every surface they are drawn on`() = looks.forEach { look ->
        look.scheme.surfaces().forEach { (surface, paper) ->
            assertContrast("${look.name}, outline on $surface", look.scheme.outline, paper, forSymbols)
        }
        val card = look.scheme.surfaceContainerHighest
        assertContrast("${look.name}, income bar", look.chart.income, card, forSymbols)
        assertContrast("${look.name}, expense bar", look.chart.expense, card, forSymbols)
        listOf("a card" to card, "the ground" to look.scheme.background).forEach { (where, paper) ->
            assertContrast("${look.name}, bar of a budget on $where", look.chart.attention, paper, forSymbols)
        }
        // The highlight behind the bars that were tapped
        assertContrast("${look.name}, income bar, tapped", look.chart.income, look.scheme.secondaryContainer, forSymbols)
        assertContrast("${look.name}, expense bar, tapped", look.chart.expense, look.scheme.secondaryContainer, forSymbols)
    }

    @Test
    fun `icons can be seen on their grounds, and the shape of a chosen one on the page`() {
        Tone.entries.forEach { tone ->
            listOf("light" to tone.light, "dark" to tone.dark).forEach { (theme, colors) ->
                assertContrast("$theme, icon in $tone", colors.content, colors.container, forText)
            }
        }
        looks.forEach { assertContrast("${it.name}, chosen icon", it.scheme.primary, it.scheme.background, forSymbols) }
    }

    @Test
    fun `every colour a category may have is shown in the tone it looks like`() {
        mapOf(
            Tone.RED to listOf(0xF44336, 0xC62828, 0xFF0000),
            Tone.ORANGE to listOf(0xFF5722, 0xFF9800, 0xEF6C00, 0xFFB74D, 0x795548, 0x5D4037, 0x8D6E63, 0xA1887F),
            Tone.YELLOW to listOf(0xFFC107, 0xFFEB3B, 0xCDDC39),
            Tone.GREEN to listOf(0x4CAF50, 0x8BC34A, 0x689F38),
            Tone.TEAL to listOf(0x009688, 0x00BCD4, 0x0097A7),
            Tone.BLUE to listOf(0x2196F3, 0x03A9F4, 0x3F51B5, 0x1565C0, 0x64B5F6),
            Tone.PURPLE to listOf(0x9C27B0, 0x673AB7, 0x5E35B1, 0xAB47BC, 0x6A1B9A, 0x9575CD),
            Tone.PINK to listOf(0xE91E63, 0xEC407A, 0xD81B60, 0xF48FB1),
            Tone.GRAY to listOf(0x9E9E9E, 0x607D8B, 0x455A64, 0x78909C, 0x000000, 0xFFFFFF)
        ).forEach { (tone, colors) ->
            colors.forEach { assertWithMessage("%06X".format(it)).that(Tone.nearest(Color(0xFF000000L or it.toLong()))).isEqualTo(tone) }
        }
    }

    @Test
    fun `income and expense stay apart for people who see colours differently`() = looks.forEach { look ->
        val pairs = mapOf(
            "amounts" to (look.money.income to look.money.expense),
            "bars" to (look.chart.income to look.chart.expense)
        )
        pairs.forEach { (what, pair) ->
            COLOUR_BLINDNESS.forEach { (kind, matrix) ->
                val difference = distance(pair.first.seenWith(matrix), pair.second.seenWith(matrix))
                assertWithMessage("${look.name}, $what, $kind").that(difference).isAtLeast(30f)
            }
        }
    }

    @Test
    fun `an expense does not look like an error`() = listOf(looks[0], looks[1]).forEach { look ->
        assertWithMessage(look.name).that(distance(look.money.expense, look.scheme.error)).isAtLeast(20f)
    }

    /** Icon, start screen and widget are drawn by the system, which can't ask the theme. */
    @Test
    fun `the colours in the resources are those of the theme`() {
        assertSame(R.color.brand, Brand)
        assertSame(R.color.on_brand, LightColorScheme.onPrimaryContainer)
        assertSame(R.color.on_brand_soft, LightColorScheme.secondaryContainer)
        assertSame(R.color.mint, Mint)
        assertSame(R.color.on_mint, OnMint)
        assertSame(R.color.accent, LightColorScheme.primary)
        assertSame(R.color.window_background, LightColorScheme.background)

        RuntimeEnvironment.setQualifiers("+night")
        assertSame(R.color.brand, DarkColorScheme.primaryContainer)
        assertSame(R.color.accent, DarkColorScheme.primary)
        assertSame(R.color.window_background, DarkColorScheme.background)
    }

    @Test
    fun `the widget can be read`() {
        val card = color(R.color.brand)
        assertContrast("amount", color(R.color.on_brand), card, forText)
        assertContrast("title", color(R.color.on_brand_soft), card, forText)
        assertContrast("plus", color(R.color.on_mint), color(R.color.mint), forText)
        assertContrast("button", color(R.color.mint), card, forSymbols)
    }

    private fun color(@ColorRes id: Int) = Color(RuntimeEnvironment.getApplication().getColor(id))

    private fun assertSame(@ColorRes id: Int, expected: Color) {
        val name = context.resources.getResourceEntryName(id)
        assertWithMessage(name).that(Integer.toHexString(color(id).toArgb())).isEqualTo(Integer.toHexString(expected.toArgb()))
    }

    /** The colour as someone sees it whose eyes lack one kind of receptors. */
    private fun Color.seenWith(matrix: List<Float>): Color {
        val linear = convert(ColorSpaces.LinearSrgb)
        fun row(index: Int) =
            (matrix[index] * linear.red + matrix[index + 1] * linear.green + matrix[index + 2] * linear.blue).coerceIn(0f, 1f)
        return Color(row(0), row(3), row(6), colorSpace = ColorSpaces.LinearSrgb)
    }

    /** How different two colours look. About 2 is just visible side by side; 100 is black and white. */
    private fun distance(one: Color, other: Color): Float {
        val a = one.convert(ColorSpaces.CieLab)
        val b = other.convert(ColorSpaces.CieLab)
        val lightness = a.component1() - b.component1()
        val greenToRed = a.component2() - b.component2()
        val blueToYellow = a.component3() - b.component3()
        return sqrt(lightness * lightness + greenToRed * greenToRed + blueToYellow * blueToYellow)
    }

    private companion object {
        /** Machado, Oliveira and Fernandes, 2009, at full strength; for linear red, green and blue. */
        val COLOUR_BLINDNESS = mapOf(
            "no red receptors" to listOf(
                0.152286f, 1.052583f, -0.204868f, 0.114503f, 0.786281f, 0.099216f, -0.003882f, -0.048116f, 1.051998f
            ),
            "no green receptors" to listOf(
                0.367322f, 0.860646f, -0.227968f, 0.280085f, 0.672501f, 0.047413f, -0.011820f, 0.042940f, 0.968881f
            ),
            "no blue receptors" to listOf(
                1.255528f, -0.076749f, -0.178779f, -0.078411f, 0.930809f, 0.147602f, 0.004733f, 0.691367f, 0.303900f
            )
        )
    }
}

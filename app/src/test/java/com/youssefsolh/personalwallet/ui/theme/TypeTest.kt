package com.youssefsolh.personalwallet.ui.theme

import android.content.Context
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Measured with the system fonts of Android, which Robolectric brings along. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val measurer = TextMeasurer(
        defaultFontFamilyResolver = createFontFamilyResolver(context),
        defaultLocaleList = LocaleList("en"),
        // Large, so that a width in whole pixels is exact enough
        defaultDensity = Density(10f),
        defaultLayoutDirection = LayoutDirection.Ltr
    )

    private val styles = with(Typography) {
        listOf(
            displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
            titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall
        )
    }

    private val digits = mapOf(
        "Latin" to '0'..'9',
        "Arabic" to '\u0660'..'\u0669',
        "Hindi" to '\u0966'..'\u096F',
        "Bengali" to '\u09E6'..'\u09EF'
    )

    /** The width of each digit of a script, written [DIGITS] times. */
    private fun widths(script: CharRange, style: TextStyle): List<Int> =
        script.map { measurer.measure(it.toString().repeat(DIGITS), style).size.width }

    @Test
    fun `all digits are equally wide, so amounts line up`() = styles.forEach { style ->
        digits.forEach { (name, script) ->
            val widths = widths(script, style)
            // The width of a digit is rounded to a whole pixel, up or down
            assertWithMessage("$name digits at ${style.fontSize}: $widths")
                .that(widths.max() - widths.min()).isAtMost(DIGITS)
        }
    }

    /** If this fails, the fonts have changed and the style may no longer need to ask for it. */
    @Test
    fun `Arabic digits differ when the style does not ask for equal ones`() {
        val widths = widths(digits.getValue("Arabic"), Typography.titleMedium.copy(fontFeatureSettings = null))
        assertThat(widths.max()).isGreaterThan(widths.min() * 5 / 4)
    }

    @Test
    fun `joined letters are not pulled apart`() = styles.forEach { style ->
        assertThat(style.letterSpacing).isEqualTo(0.sp)
    }

    private companion object {
        const val DIGITS = 10
    }
}

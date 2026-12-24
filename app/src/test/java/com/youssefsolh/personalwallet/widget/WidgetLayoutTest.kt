package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The home screen decides how large the widget is, and every language needs its own room. Whatever
 * the size, nothing may be cut off without a sign: above all no amount, which would then look like a
 * smaller one.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "xhdpi")
class WidgetLayoutTest(private val language: AppLanguage) {

    /** In dp. The smallest ones are what xml/balance_widget.xml allows, without and with the button. */
    private class Size(val width: Int, val height: Int, val withButton: Boolean)

    private class Drawn(val name: String, val title: TextView, val text: TextView)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val previousLocale = Locale.getDefault()

    @Before
    fun useLanguage() {
        val direction = if (language == AppLanguage.ARABIC) "ldrtl" else "ldltr"
        RuntimeEnvironment.setQualifiers("+${language.tag}-$direction")
        Locale.setDefault(Locale.forLanguageTag(language.tag))
    }

    @After
    fun restore() {
        Locale.setDefault(previousLocale)
    }

    /** The [state] in every size, with usual and with the largest text. */
    private fun draw(state: BalanceWidgetState): List<Drawn> = listOf(1f, 2f).flatMap { fontScale ->
        RuntimeEnvironment.setFontScale(fontScale)
        SIZES.map { size ->
            val views = BalanceWidgetViews.build(context, state)
            if (size.withButton) views.setViewVisibility(R.id.widget_add, View.VISIBLE)
            val view = views.apply(context, FrameLayout(context))
            fun pixels(dp: Int) = (dp * context.resources.displayMetrics.density).roundToInt()
            view.measure(
                MeasureSpec.makeMeasureSpec(pixels(size.width), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(pixels(size.height), MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            Drawn(
                name = "${size.width} by ${size.height} dp, text size $fontScale, ${state::class.simpleName}",
                title = view.findViewById(R.id.widget_title),
                text = view.findViewById(R.id.widget_text)
            )
        }
    }

    private fun balance(amount: String, symbol: String) = BalanceWidgetState.Balance(BigDecimal(amount), MoneyUnit(symbol))

    @Test
    fun `an ordinary amount is there completely`() = draw(balance("16031.62", "$")).forEach { drawn ->
        assertWithMessage("${drawn.name}: lines").that(drawn.text.layout.lineCount).isEqualTo(1)
        assertWithMessage("${drawn.name}: left out").that(drawn.text.layout.getEllipsisCount(0)).isEqualTo(0)
    }

    /** What does not fit would otherwise be on a second line, which nobody sees. */
    @Test
    fun `an amount that is too long does not look like a smaller one`() = draw(balance("1234567890123.45", "LBP")).forEach { drawn ->
        assertWithMessage(drawn.name).that(drawn.text.layout.lineCount).isEqualTo(1)
    }

    @Test
    fun `no line is cut off at its lower edge`() {
        val states = listOf(balance("16031.62", "$"), BalanceWidgetState.Locked, BalanceWidgetState.OpenApp)
        states.flatMap(::draw).forEach { drawn ->
            listOf(drawn.title, drawn.text).forEach { view ->
                assertWithMessage("${drawn.name}: ${view.text}").that(view.layout.height).isAtMost(view.height)
            }
        }
    }

    companion object {
        private val SIZES = listOf(
            Size(110, 48, withButton = false),
            Size(140, 48, withButton = true),
            Size(230, 72, withButton = true),
            Size(328, 200, withButton = true)
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = AppLanguage.entries.map { arrayOf(it) }
    }
}

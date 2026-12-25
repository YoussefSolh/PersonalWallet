package com.youssefsolh.personalwallet.widget

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.screenshot.LeftSamples
import com.youssefsolh.personalwallet.screenshot.PlanningSampleData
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

    /** In dp. */
    private class Size(val width: Int, val height: Int)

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
            val views = BalanceWidgetViews.build(context, state, size.width >= BalanceWidgetViews.WIDTH_WITH_BUTTON)
            val view = views.apply(context, FrameLayout(context))
            layOut(view, size)
            Drawn(
                name = "${size.width} by ${size.height} dp, text size $fontScale, ${state::class.simpleName}",
                title = view.findViewById(R.id.widget_title),
                text = view.findViewById(R.id.widget_text)
            )
        }
    }

    private fun layOut(view: View, size: Size) {
        fun pixels(dp: Int) = (dp * context.resources.displayMetrics.density).roundToInt()
        view.measure(
            MeasureSpec.makeMeasureSpec(pixels(size.width), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(pixels(size.height), MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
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

    /** Every line of the widget with the budgets: the title, the names, and what is left. */
    private fun drawBudgets(state: WidgetState<BudgetsOnWidget>): List<Pair<String, List<TextView>>> = listOf(1f, 2f).flatMap { fontScale ->
        RuntimeEnvironment.setFontScale(fontScale)
        BUDGET_SIZES.map { size ->
            val view = BudgetsWidgetViews.build(context, state, BudgetsWidgetViews.Size(size.width, size.height)).apply(context, FrameLayout(context))
            layOut(view, size)
            // Wholly inside the widget, and not only inside a line that is itself cut off
            view.findViewById<ViewGroup>(R.id.widget_rows)?.let { rows ->
                val place = Rect(0, 0, rows.width, rows.height)
                (view as ViewGroup).offsetDescendantRectToMyCoords(rows, place)
                assertWithMessage("${size.width} by ${size.height}: top").that(place.top).isAtLeast(0)
                assertWithMessage("${size.width} by ${size.height}: bottom").that(place.bottom).isAtMost(view.height)
            }
            "${size.width} by ${size.height} dp, text size $fontScale" to view.allTexts()
        }
    }

    private fun View.allTexts(): List<TextView> = when {
        visibility != View.VISIBLE -> emptyList()
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).allTexts() }
        else -> listOfNotNull(this as? TextView)
    }

    @Test
    fun `the budgets that are shown are there completely`() {
        val all = PlanningSampleData.budgets.overview!!
        val states = listOf(
            WidgetState.Ready(BudgetsOnWidget(all.unit, all.budgets.take(3))),
            WidgetState.Ready(BudgetsOnWidget(all.unit, emptyList())),
            WidgetState.Locked
        )
        states.flatMap(::drawBudgets).forEach { (name, texts) ->
            assertWithMessage(name).that(texts).isNotEmpty()
            texts.forEach { view ->
                assertWithMessage("$name: ${view.text}").that(view.layout.height).isAtMost(view.height)
            }
        }
    }

    @Test
    fun `what is left until pay day is there completely`() {
        listOf(LeftSamples.left, LeftSamples.missing, LeftSamples.question).forEach { overview ->
            val state = WidgetState.Ready(LeftOnWidget(overview.left))
            for (size in SIZES) {
                val view = LeftWidgetViews.build(context, state, size.width >= BalanceWidgetViews.WIDTH_WITH_BUTTON).apply(context, FrameLayout(context))
                layOut(view, size)
                view.allTexts().forEach { text ->
                    assertWithMessage("${size.width} by ${size.height}: ${text.text}").that(text.layout.height).isAtMost(text.height)
                }
            }
        }
    }

    companion object {
        private val BUDGET_SIZES = listOf(Size(110, 48), Size(180, 110), Size(250, 160), Size(BudgetsWidgetViews.WIDTH_FOR_ONE_LINE, 48), Size(328, 200))

        /** The first is what xml/balance_widget.xml allows, the second the narrowest one with the button. */
        private val SIZES = listOf(Size(110, 48), Size(BalanceWidgetViews.WIDTH_WITH_BUTTON, 48), Size(230, 72), Size(328, 200))

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = AppLanguage.entries.map { arrayOf(it) }
    }
}

package com.youssefsolh.personalwallet.screenshot

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import com.youssefsolh.personalwallet.widget.BudgetsOnWidget
import com.youssefsolh.personalwallet.widget.BudgetsWidgetViews
import com.youssefsolh.personalwallet.widget.LeftOnWidget
import com.youssefsolh.personalwallet.widget.LeftWidgetViews
import com.youssefsolh.personalwallet.widget.WidgetState
import com.youssefsolh.personalwallet.widget.paint
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/** The widgets with what is left until pay day and with the budgets, over the colours of three wallpapers. */
@Config(qualifiers = "+h1250dp")
class WidgetPicturesTest : ScreenPictures() {

    private val left = WidgetState.Ready(LeftOnWidget(LeftSamples.left.left))
    private val missing = WidgetState.Ready(LeftOnWidget(LeftSamples.missing.left))
    private val unknown = WidgetState.Ready(LeftOnWidget(null))
    private val budgets = PlanningSampleData.budgets.overview!!.let { WidgetState.Ready(BudgetsOnWidget(it.unit, it.budgets.take(3))) }
    private val noBudgets = WidgetState.Ready(BudgetsOnWidget(budgets.content.unit, emptyList()))

    @Test
    fun light() = capturePage("widgets_light")

    @Test
    fun dark() {
        RuntimeEnvironment.setQualifiers("+night")
        capturePage("widgets_dark")
    }

    @Test
    fun arabic() {
        RuntimeEnvironment.setQualifiers("+ar-ldrtl")
        Locale.setDefault(Locale.forLanguageTag("ar"))
        capturePage("widgets_ar")
    }

    @Test
    fun largeText() {
        RuntimeEnvironment.setFontScale(2f)
        capturePage("widgets_large")
    }

    private fun capturePage(name: String) = drawAtRest("src/test/screenshots/$name.png") {
        Column {
            Wallpaper(Color(0xFFF4EFE6)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Left(left, 110, 48)
                    Left(left, BalanceWidgetViews.WIDTH_WITH_BUTTON, 48)
                }
                Left(missing, 230, 72)
                Left(unknown, 230, 72)
                Left(WidgetState.Locked, 230, 72)
            }
            Wallpaper(Color(0xFF14161B)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Budgets(budgets, 110, 48)
                    Budgets(budgets, 180, 110)
                }
                Budgets(budgets, 230, 160)
                Budgets(budgets, 328, 160)
                Budgets(noBudgets, 230, 72)
                Budgets(WidgetState.Hidden, 230, 72)
            }
            Wallpaper(Color(0xFF1E7F5C)) {
                Budgets(budgets, 328, 110, fromWallpaper = true)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Preview(R.layout.widget_left_preview, 150, 72)
                    Preview(R.layout.widget_budgets_preview, 166, 126)
                }
            }
        }
    }

    @Composable
    private fun Wallpaper(color: Color, content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.background(color).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) { content() }
    }

    @Composable
    private fun Left(state: WidgetState<LeftOnWidget>, width: Int, height: Int) = Widget(width, height) { context ->
        LeftWidgetViews.build(context, state, hasRoomForButton = width >= BalanceWidgetViews.WIDTH_WITH_BUTTON).applyIn(context)
    }

    @Composable
    private fun Budgets(state: WidgetState<BudgetsOnWidget>, width: Int, height: Int, fromWallpaper: Boolean = false) =
        Widget(width, height) { context ->
            BudgetsWidgetViews.build(context, state, BudgetsWidgetViews.Size(width, height), fromWallpaper).paint(fromWallpaper).applyIn(context)
        }

    /** As it is in the list of widgets. */
    @Composable
    private fun Preview(@LayoutRes layout: Int, width: Int, height: Int) =
        Widget(width, height) { context -> RemoteViews(context.packageName, layout).applyIn(context) }

    private fun RemoteViews.applyIn(context: Context): View = apply(context, FrameLayout(context))

    @Composable
    private fun Widget(width: Int, height: Int, view: (Context) -> View) = AndroidView(
        factory = { context -> FrameLayout(context).apply { addView(view(context)) } },
        modifier = Modifier.size(width.dp, height.dp)
    )
}

package com.youssefsolh.personalwallet.widget

import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.youssefsolh.personalwallet.R

/**
 * The widget in the app's own colours, or in those of the wallpaper: the same strong card with white
 * on it. The home screen looks the colours up, so they change with the wallpaper.
 */
fun RemoteViews.paint(fromWallpaper: Boolean): RemoteViews {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColors(fromWallpaper)
    return this
}

/**
 * Sets them in both cases, although the layout has the app's colours already: the home screen keeps
 * the widget from the last update, and with it the colours it had then.
 */
@RequiresApi(Build.VERSION_CODES.S)
private fun RemoteViews.setColors(fromWallpaper: Boolean) {
    fun pick(wallpaper: Int, app: Int) = if (fromWallpaper) wallpaper else app
    setColorStateList(android.R.id.background, "setBackgroundTintList", pick(android.R.color.system_accent1_600, R.color.brand))
    setColor(R.id.widget_title, "setTextColor", pick(android.R.color.system_accent1_100, R.color.on_brand_soft))
    setColor(R.id.widget_text, "setTextColor", pick(android.R.color.system_accent1_0, R.color.on_brand))
    setColorStateList(R.id.widget_add, "setBackgroundTintList", pick(android.R.color.system_accent1_200, R.color.mint))
    setColorStateList(R.id.widget_add, "setImageTintList", pick(android.R.color.system_accent1_900, R.color.on_mint))
}

/** One line of the widget with the budgets, in the same colours. */
fun RemoteViews.paintBudget(fromWallpaper: Boolean): RemoteViews {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        fun pick(wallpaper: Int, app: Int) = if (fromWallpaper) wallpaper else app
        setColor(R.id.widget_budget_name, "setTextColor", pick(android.R.color.system_accent1_100, R.color.on_brand_soft))
        setColor(R.id.widget_budget_rest, "setTextColor", pick(android.R.color.system_accent1_0, R.color.on_brand))
        setColorStateList(R.id.widget_budget_bar, "setProgressTintList", pick(android.R.color.system_accent1_200, R.color.mint))
    }
    return this
}

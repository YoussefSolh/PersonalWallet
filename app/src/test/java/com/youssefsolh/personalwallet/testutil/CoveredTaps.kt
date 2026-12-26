package com.youssefsolh.personalwallet.testutil

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode

/** A tap on this in the window it is in, with the [flags] that Android gives it when something lies over that window. */
fun SemanticsNode.tapInItsWindow(flags: Int) {
    var view: View = (root as ViewRootForTest).view
    val window = view.rootView
    val place = MotionEvent.PointerCoords().apply { x = boundsInRoot.center.x; y = boundsInRoot.center.y; pressure = 1f; size = 1f }
    while (view !== window) {
        place.x += view.left
        place.y += view.top
        view = view.parent as View
    }
    val finger = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_FINGER }
    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { index, action ->
        val event = MotionEvent.obtain(
            0L, index * 50L, action, 1, arrayOf(finger), arrayOf(place), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags
        )
        window.dispatchTouchEvent(event)
        event.recycle()
    }
}

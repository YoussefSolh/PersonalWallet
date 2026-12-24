package com.youssefsolh.personalwallet.screenshot

import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.google.common.truth.Truth.assertWithMessage

/**
 * Checks everything on the screen that can be tapped, in all windows, the way a screen reader and a
 * finger meet it: it has a name, it says what it is, and it is at least 48dp wide and high.
 */
internal fun assertUsableByEveryone(picture: String) {
    val problems = WindowInspector.getGlobalWindowViews().flatMap { it.compositions() }
        .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
        .filter { it.isTappable }
        .flatMap { node -> node.problems().map { "$it: ${node.description}" } }
        .distinct()
    assertWithMessage("what is hard to use in %s", picture).that(problems).isEmpty()
}

private fun View.compositions(): List<RootForTest> =
    listOfNotNull(this as? RootForTest) + ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).compositions() } }.orEmpty())

private val SemanticsNode.isTappable: Boolean
    get() = SemanticsActions.OnClick in config || SemanticsProperties.ToggleableState in config

private val SemanticsNode.isTextField: Boolean get() = SemanticsProperties.EditableText in config

private val SemanticsNode.name: String
    get() = (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).filter { it.isNotBlank() }.joinToString()

private val SemanticsNode.description: String
    get() = "“${name.take(60)}” ${config.getOrNull(SemanticsProperties.Role) ?: ""} ${touchSize()}"

private fun SemanticsNode.touchSize(): Pair<Float, Float> = with(layoutInfo.density) { touchBoundsInRoot.width.toDp().value to touchBoundsInRoot.height.toDp().value }

private fun SemanticsNode.problems(): List<String> = buildList {
    val whole = this@problems.size
    if (name.isBlank() && !isTextField) add("no name")
    if (SemanticsProperties.Role !in config && !isTextField) add("does not say what it is")
    // What is scrolled half out of the window is larger than what is to be seen of it
    val isWhole = boundsInRoot.width >= whole.width - 1 && boundsInRoot.height >= whole.height - 1
    val (width, height) = touchSize()
    if (isWhole && (width < SMALLEST || height < SMALLEST)) add("too small")
}

/** 48dp, but for what rounding takes away. */
private const val SMALLEST = 47.5f

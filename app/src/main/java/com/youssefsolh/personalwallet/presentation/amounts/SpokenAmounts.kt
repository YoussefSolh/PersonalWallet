package com.youssefsolh.personalwallet.presentation.amounts

import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.TtsSpan
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeProviderCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.HIDDEN_AMOUNT
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden

/**
 * Lets screen readers say "hidden" where an amount is hidden. They would count the dots instead.
 *
 * It listens in on what the window tells them, so that no text on a screen needs a description of its
 * own for this. A dialog, a menu and a sheet are windows of their own: one that shows amounts has this
 * in its content, and the app has it once for all its screens.
 */
@Composable
fun SpokenAmounts() {
    val view = LocalView.current
    val word = stringResource(R.string.amount_hidden)
    DisposableEffect(view, word) {
        // Once is enough: a part of a screen can have it as well as the window it is in
        val original = ViewCompat.getAccessibilityDelegate(view)?.takeUnless { it is SpeakingDelegate }
        if (original != null) ViewCompat.setAccessibilityDelegate(view, SpeakingDelegate(original, word))
        onDispose { if (original != null) ViewCompat.setAccessibilityDelegate(view, original) }
    }
}

/** The same for a text outside the app's own windows, such as a notification: [word] is said for the dots. */
fun String.withSpokenAmounts(word: String): CharSequence {
    if (HIDDEN_AMOUNT !in this) return this
    return SpannableString(this).also { text ->
        Regex.fromLiteral(HIDDEN_AMOUNT).findAll(this).forEach {
            text.setSpan(TtsSpan.TextBuilder(word).build(), it.range.first, it.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

/** Compose tells screen readers everything through the node provider of [original]. */
private class SpeakingDelegate(private val original: AccessibilityDelegateCompat, private val word: String) :
    AccessibilityDelegateCompat() {

    private var provider: SpeakingProvider? = null

    override fun getAccessibilityNodeProvider(host: View): AccessibilityNodeProviderCompat? {
        val inner = original.getAccessibilityNodeProvider(host) ?: return null
        return provider?.takeIf { it.inner === inner } ?: SpeakingProvider(inner, word).also { provider = it }
    }
}

private class SpeakingProvider(val inner: AccessibilityNodeProviderCompat, private val word: String) :
    AccessibilityNodeProviderCompat() {

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfoCompat? =
        inner.createAccessibilityNodeInfo(virtualViewId)?.withWord()

    override fun findFocus(focus: Int): AccessibilityNodeInfoCompat? = inner.findFocus(focus)?.withWord()

    override fun findAccessibilityNodeInfosByText(text: String, virtualViewId: Int): List<AccessibilityNodeInfoCompat>? =
        inner.findAccessibilityNodeInfosByText(text, virtualViewId)

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean =
        inner.performAction(virtualViewId, action, arguments)

    override fun addExtraDataToAccessibilityNodeInfo(
        virtualViewId: Int,
        info: AccessibilityNodeInfoCompat,
        extraDataKey: String,
        arguments: Bundle?
    ) = inner.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)

    /** A description is read out instead of the text. What somebody types stays as it is. */
    private fun AccessibilityNodeInfoCompat.withWord(): AccessibilityNodeInfoCompat = apply {
        if (!areAmountsHidden || isEditable) return@apply
        val said = (contentDescription ?: text)?.toString() ?: return@apply
        if (HIDDEN_AMOUNT in said) contentDescription = said.replace(HIDDEN_AMOUNT, word)
    }
}

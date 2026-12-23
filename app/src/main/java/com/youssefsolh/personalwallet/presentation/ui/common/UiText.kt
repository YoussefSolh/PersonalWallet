package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Text a view model hands to a screen without needing a Context: a string resource
 * with its arguments, or text that came from the user's own data.
 */
sealed interface UiText {
    data class Resource(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** Only for the user's own data (a wallet name, a description). Never exception text. */
    data class Plain(val text: String) : UiText

    fun asString(context: Context): String = when (this) {
        is Resource -> if (args.isEmpty()) {
            context.getString(id)
        } else {
            context.getString(id, *args.map { if (it is UiText) it.asString(context) else it }.toTypedArray())
        }
        is Plain -> text
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Resource(id, args.toList())

@Composable
fun UiText.asString(): String {
    // Read so the text is resolved again when the locale changes
    LocalConfiguration.current
    return asString(LocalContext.current)
}

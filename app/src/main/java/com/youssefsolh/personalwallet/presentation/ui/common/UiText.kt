package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import java.math.BigDecimal

/**
 * Text a view model hands to a screen without needing a Context: a string resource
 * with its arguments, or text that came from the user's own data.
 */
sealed interface UiText {
    data class Resource(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** Says how many, in the form that goes with the number. */
    data class Counted(@PluralsRes val id: Int, val count: Int) : UiText

    /** Only for the user's own data (a wallet name, a description). Never exception text. */
    data class Plain(val text: String) : UiText

    /** The wallet of a savings goal as it is [stored], with its emoji. Whether that shows is a setting, see [displayName]. */
    data class GoalName(val stored: String) : UiText

    /** One after the other: "Groceries, Household". */
    data class Listed(val items: List<UiText>) : UiText

    /** Written when it is shown, because the user may have hidden all amounts by then. */
    data class Money(val amount: BigDecimal, val unit: MoneyUnit) : UiText

    /** Where no screen is, [drawnIcons] has to be read from the settings. */
    fun asString(context: Context, drawnIcons: Boolean = true): String = when (this) {
        is Resource -> if (args.isEmpty()) {
            context.getString(id)
        } else {
            context.getString(id, *args.map { if (it is UiText) it.asString(context, drawnIcons) else it }.toTypedArray())
        }
        is Counted -> context.resources.getQuantityString(id, count, count)
        is Plain -> text
        is GoalName -> goalName(stored, drawnIcons)
        is Listed -> items.joinToString(context.getString(R.string.list_separator)) { it.asString(context, drawnIcons) }
        is Money -> formatMoney(amount, unit)
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Resource(id, args.toList())

@Composable
fun UiText.asString(): String {
    // Read so the text is resolved again when the locale changes
    LocalConfiguration.current
    return asString(LocalContext.current, LocalDrawnIcons.current)
}

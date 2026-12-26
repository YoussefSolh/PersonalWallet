package com.youssefsolh.personalwallet.presentation.ui.common

import android.annotation.SuppressLint
import android.content.ClipData
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.AndroidClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.util.AmountInput
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import java.math.BigDecimal

/**
 * The field for an amount of money in every form.
 *
 * [value] is plain text, such as "1234.5": it means the same in every language, so a view model
 * keeps it as it is and reads it with [MoneyParser.parsePlain]. The field shows it with the
 * user's own digits and separators and understands whatever is typed or pasted, see [AmountInput].
 *
 * [unit] is how amounts in the currency are written, null as long as no currency is chosen. The
 * symbol stands on the side where the language writes it. With [allowNegative] there is a button
 * for the sign, because not every number keyboard has a minus.
 */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    unit: MoneyUnit?,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    hint: String? = null,
    enabled: Boolean = true,
    allowNegative: Boolean = false,
    /** What a screen reader says instead of [label], where several fields have the same one. */
    spokenLabel: String = label,
    imeAction: ImeAction = ImeAction.Next,
    /** With it the keyboard's action key is Done, and calls this. */
    onDone: (() -> Unit)? = null
) {
    val decimals = unit?.decimals ?: CurrencyDecimals.DEFAULT
    NumberField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        decimals = decimals,
        symbol = unit?.symbol.orEmpty(),
        placeholder = formatOpenly(BigDecimal.ZERO, MoneyUnit(symbol = "", decimals)),
        error = error,
        hint = hint,
        enabled = enabled,
        allowNegative = allowNegative,
        spokenLabel = spokenLabel,
        imeAction = imeAction,
        onDone = onDone
    )
}

/** The same for any number above zero with as many [decimals] as it needs, such as an exchange rate. */
@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimals: Int? = null,
    /** Null when there never is one, empty while the currency is not known yet. */
    symbol: String? = null,
    placeholder: String? = null,
    error: UiText? = null,
    hint: String? = null,
    enabled: Boolean = true,
    allowNegative: Boolean = false,
    /** What a screen reader says instead of [label], where several fields have the same one. */
    spokenLabel: String = label,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null
) {
    // A change of language or country brings another configuration
    val style = remember(LocalConfiguration.current) { MoneyStyle.of() }
    val input = remember(style, decimals, allowNegative) { AmountInput(decimals, style, allowNegative) }
    val state = remember { NumberFieldState(value) }
    state.follow(value)
    val room = rememberLabelRoom()

    // The place for the symbol is there from the start. One that is added to a text field later stays invisible
    val besideNumber: (@Composable () -> Unit)? = symbol?.let { { Text(if (it.isBlank()) "" else style.besideNumber(it)) } }
    val changeSign = stringResource(R.string.cd_amount_change_sign)
    val clipboard = LocalClipboard.current
    CompositionLocalProvider(LocalClipboard provides remember(clipboard, style) { clipboard.forNumbers(style) }) {
        OutlinedTextField(
            value = state.field,
            onValueChange = { state.change(it, input)?.let(onValueChange) },
            label = { FieldLabel(label, spokenLabel, room) },
            modifier = modifier
                .fillMaxWidth()
                .below(room)
                .showsProblem(error)
                .then(if (onDone == null) Modifier.goesOnWithEnter() else Modifier),
            enabled = enabled,
            singleLine = true,
            // Numbers run from left to right in every language, but start where the language does
            textStyle = LocalTextStyle.current.copy(
                textDirection = TextDirection.Ltr,
                textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
            ),
            visualTransformation = remember(style) { NumberTransformation(style) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = if (onDone != null) ImeAction.Done else imeAction
            ),
            keyboardActions = KeyboardActions(onDone = onDone?.let { act -> { act() } }),
            prefix = besideNumber.takeIf { style.symbolFirst },
            suffix = besideNumber.takeUnless { style.symbolFirst },
            placeholder = placeholder?.let { { Text(it) } },
            trailingIcon = if (allowNegative) {
                {
                    IconButton(
                        onClick = { onValueChange(if (value.startsWith('-')) value.drop(1) else "-$value") },
                        enabled = enabled,
                        modifier = Modifier
                            // Whoever goes through the form with a real keyboard has a minus there
                            .focusProperties { canFocus = false }
                            .semantics { contentDescription = changeSign }
                    ) {
                        Text("±", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            } else {
                null
            },
            isError = error != null,
            supportingText = supportingLine(error, hint)
        )
    }
}

/** What a number field remembers between two keys: the cursor, and which separators were typed. */
private class NumberFieldState(value: String) {
    private var typed = AmountInput.State(value)

    /** The text of the form, and the ones it was told that have not come back from it yet. */
    private var formText = value
    private val underway = mutableListOf<String>()

    var field by mutableStateOf(TextFieldValue(value, TextRange(value.length)))
        private set

    /**
     * Takes over a text that the form has set itself, such as a converted amount. The form can
     * be a key or two behind someone who types fast, which is no reason to go back.
     */
    fun follow(value: String) {
        if (value == formText) return
        formText = value
        if (value == typed.text) {
            underway.clear()
        } else if (value !in underway) {
            underway.clear()
            typed = AmountInput.State(value)
            field = TextFieldValue(value, TextRange(value.length))
        }
    }

    /** Returns the new plain text, or null when only the cursor moved. */
    fun change(new: TextFieldValue, input: AmountInput): String? {
        val before = typed.text
        if (new.text == before) {
            field = new
            return null
        }
        typed = input.change(typed, new.text, new.selection.end)
        field = if (typed.text == new.text && typed.cursor == new.selection.end) {
            new
        } else {
            TextFieldValue(typed.text, TextRange(typed.cursor))
        }
        if (typed.text == before) return null
        underway += typed.text
        return typed.text
    }
}

/** The same clipboard, but amounts are copied as they are seen. */
@SuppressLint("VisibleForTests") // Text fields refuse any other kind of clipboard on Android
private fun Clipboard.forNumbers(style: MoneyStyle): Clipboard =
    if (this is AndroidClipboard) NumberClipboard(this, style) else this

/** Copies what is seen, "1.234,50", so that it is read the same way wherever it is pasted. */
@SuppressLint("VisibleForTests")
private class NumberClipboard(private val clipboard: AndroidClipboard, private val style: MoneyStyle) :
    AndroidClipboard by clipboard {
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val text = clipEntry?.clipData?.getItemAt(0)?.text?.toString()
        // What is not a number stays as it was pasted
        if (text == null || !MoneyParser.isPlain(text)) return clipboard.setClipEntry(clipEntry)
        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, style.show(text).text)))
    }
}

/** Shows plain text with the digits and separators of [style]. */
private data class NumberTransformation(private val style: MoneyStyle) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        // What is not a number is shown as it was pasted
        if (!MoneyParser.isPlain(text.text)) return TransformedText(text, OffsetMapping.Identity)
        val shown = style.show(text.text)
        return TransformedText(
            AnnotatedString(shown.text),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = shown.toShown(offset)
                override fun transformedToOriginal(offset: Int): Int = shown.toPlain(offset)
            }
        )
    }
}

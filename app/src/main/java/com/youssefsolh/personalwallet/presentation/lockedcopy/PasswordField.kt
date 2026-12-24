package com.youssefsolh.personalwallet.presentation.lockedcopy

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.PasswordRules
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.showsProblem

/**
 * A field for a password, with a button that shows what was typed when there is [onShownChange].
 *
 * Its [state] comes from [rememberPassword]. The phone's password manager may fill the field in, or offer to save a
 * [isNew] password.
 */
@Composable
internal fun PasswordField(
    state: TextFieldState,
    label: String,
    isShown: Boolean,
    modifier: Modifier = Modifier,
    onShownChange: ((Boolean) -> Unit)? = null,
    isNew: Boolean = false,
    error: UiText? = null,
    hint: String? = null,
    enabled: Boolean = true,
    /** What the keyboard's action key does in the last field. */
    onDone: (() -> Unit)? = null,
    /** What it does in another one. Without this it would go to the button that shows the password. */
    onNext: (() -> Unit)? = null
) {
    val line = error?.asString() ?: hint
    val length = state.text.length
    OutlinedSecureTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .showsProblem(error)
            .semantics {
                contentType = if (isNew) ContentType.NewPassword else ContentType.Password
                // Other apps that read the screen get what is on it, as from Android's own fields, and not more
                if (!isShown) editableText = AnnotatedString(DOT.repeat(length))
            },
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = onShownChange?.let { change -> { ShowButton(isShown, enabled, change) } },
        supportingText = line?.let { text ->
            {
                // An error comes after a button was pressed, somewhere else than here. So it is read out
                Text(text, modifier = if (error == null) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        },
        isError = error != null,
        inputTransformation = InputTransformation.maxLength(PasswordRules.MAX_LENGTH),
        textObfuscationMode = if (isShown) TextObfuscationMode.Visible else TextObfuscationMode.System,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next
        ),
        onKeyboardAction = (onDone ?: onNext)?.let { act -> KeyboardActionHandler { act() } }
    )
}

private const val DOT = "\u2022"

@Composable
private fun ShowButton(isShown: Boolean, enabled: Boolean, onShownChange: (Boolean) -> Unit) {
    IconButton(onClick = { onShownChange(!isShown) }, enabled = enabled) {
        Icon(
            imageVector = if (isShown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = stringResource(if (isShown) R.string.backup_password_hide else R.string.backup_password_show)
        )
    }
}

/**
 * What is typed into a [PasswordField]. It is still there after the phone was turned, and gone as soon as the field is.
 * Never use rememberTextFieldState() instead: that one gives the text to Android, which writes it down when it closes the
 * app in the background. [name] tells the fields of one screen apart.
 */
@Composable
internal fun rememberPassword(name: String): TextFieldState {
    val typed = viewModel { TypedPasswords() }
    val activity = LocalActivity.current
    val state = remember(typed, name) { typed.fields.getOrPut(name) { TextFieldState() } }
    DisposableEffect(typed, state) {
        typed.fields[name] = state
        onDispose { if (activity?.isChangingConfigurations != true) typed.fields.remove(name, state) }
    }
    return state
}

/** Lives in memory only. */
internal class TypedPasswords : ViewModel() {
    val fields = mutableMapOf<String, TextFieldState>()
}

/**
 * To [leave] a page or a dialog with a password that was typed and is not in use. When the last field is gone, Compose
 * tells the phone's password manager that all is done. It would offer to save what opens nothing, even in the place of
 * the right password, so it has to forget that before.
 */
@Composable
internal fun withoutSaving(leave: () -> Unit): () -> Unit {
    val autofill = LocalAutofillManager.current
    return {
        autofill?.cancel()
        leave()
    }
}

/** A copy of what was typed, which can be wiped after use, unlike a String. */
internal fun TextFieldState.password() = CharArray(text.length) { text[it] }

/** Keeps a screen with a password out of screenshots and of the preview among the recent apps. */
@Composable
internal fun NoScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        // With app lock on this is so on every screen, and has to stay so
        val wasBlocked = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (!wasBlocked) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

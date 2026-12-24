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
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.PasswordRules
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.asString

/**
 * A field for a password, with a button that shows what was typed when there is [onShownChange].
 *
 * Remember its [state] with `remember { TextFieldState() }` and never with rememberTextFieldState(): that one gives the
 * text to Android, which writes it down when it closes the app in the background.
 *
 * The phone's password manager may fill the field in, or offer to save a [isNew] password.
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
    /** With it the keyboard's action key is Done, and calls this. */
    onDone: (() -> Unit)? = null
) {
    val line = error?.asString() ?: hint
    OutlinedSecureTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentType = if (isNew) ContentType.NewPassword else ContentType.Password },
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
        onKeyboardAction = onDone?.let { act -> KeyboardActionHandler { act() } }
    )
}

@Composable
private fun ShowButton(isShown: Boolean, enabled: Boolean, onShownChange: (Boolean) -> Unit) {
    IconButton(onClick = { onShownChange(!isShown) }, enabled = enabled) {
        Icon(
            imageVector = if (isShown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = stringResource(if (isShown) R.string.backup_password_hide else R.string.backup_password_show)
        )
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

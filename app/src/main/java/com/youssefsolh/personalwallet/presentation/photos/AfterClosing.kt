package com.youssefsolh.personalwallet.presentation.photos

import android.content.Context
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject
import javax.inject.Singleton

/** For what was begun on a screen and has to be finished although that screen is closed. */
@Singleton
class AfterClosing(
    val scope: CoroutineScope,
    /** Shows a message on whichever screen is open now. */
    val tell: (UiText) -> Unit
) {
    @Inject constructor(@ApplicationContext context: Context, look: LookSettings) : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        tell = { message ->
            // Outside an activity the language chosen in the app has to be asked for
            val text = message.asString(ContextCompat.getContextForLanguage(context), drawnIcons = look.look.value?.drawnIcons ?: true)
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    )
}

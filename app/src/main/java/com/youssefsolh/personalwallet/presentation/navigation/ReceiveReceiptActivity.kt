package com.youssefsolh.personalwallet.presentation.navigation

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader

/**
 * Takes the text of a receipt that another app shares. Any app can start this, with anything in it, so of all that
 * comes along only a text is looked at, and no more than a receipt can have. It shows no window, reads nothing
 * itself and answers nothing: the text waits in [OpenRequests] until the app is unlocked, and then fills in the form
 * for an expense, which only the user can save.
 */
class ReceiveReceiptActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedText()?.let { OpenRequests.ask(ReceiptText(it)) }
        // The way the launcher does it, and nothing of the request goes along
        startActivity(
            Intent.makeMainActivity(ComponentName(this, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    private fun sharedText(): String? = try {
        intent.takeIf { it.action == Intent.ACTION_SEND && it.type == TEXT }
            ?.getCharSequenceExtra(Intent.EXTRA_TEXT)
            ?.let { it.subSequence(0, minOf(it.length, ReceiptReader.MAX_LENGTH)).toString() }
            ?.takeIf { it.isNotBlank() }
    } catch (e: RuntimeException) {
        // What stands beside the text may be of a class that does not exist here
        Log.w(TAG, "What was shared can't be read", e)
        null
    }

    private companion object {
        const val TAG = "ReceiveReceiptActivity"
        const val TEXT = "text/plain"
    }
}

/** Asks for the form of an expense with the text of a receipt, see [OpenRequests]. */
class ReceiptText(val text: String)

/**
 * Hands the text of a receipt over to the form that opens for it. It does not go with the route: Android stores routes,
 * and the text is to be kept nowhere.
 */
object SharedReceipt {
    private var text: String? = null

    @Synchronized
    fun put(text: String) {
        this.text = text
    }

    /** It is handed out once. */
    @Synchronized
    fun take(): String? = text.also { text = null }
}

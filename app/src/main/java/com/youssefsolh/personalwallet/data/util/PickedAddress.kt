package com.youssefsolh.personalwallet.data.util

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

/**
 * For the address of a file or a picture that the user has chosen on a screen of another app. Such a
 * screen hands over the address of a content provider. A path is refused, because it could be the one
 * of a file of this app, and nothing but the app itself may read those or write to them.
 */
fun Uri.requirePicked(): Uri = apply {
    if (scheme != ContentResolver.SCHEME_CONTENT) throw IOException("This is not the address of a picked file")
}
